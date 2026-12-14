SHELL := /bin/bash
.DEFAULT_GOAL := sim

PROJECT := ios/Chant.xcodeproj
SCHEME := Chant
BUNDLE_ID := app.chant.aumnamahshivaya
DERIVED_DATA := build/ios
SIMULATOR ?=
AUTOSTART ?=

SIM_APP := $(DERIVED_DATA)/Build/Products/Debug-iphonesimulator/$(SCHEME).app
SIMULATOR_ID = python3 tools/ios_simulator.py "$(SIMULATOR)"
XCODEBUILD := xcodebuild -project $(PROJECT) -scheme $(SCHEME) -configuration Debug -derivedDataPath $(DERIVED_DATA) -quiet

ANDROID_SDK := $(or $(ANDROID_HOME),$(ANDROID_SDK_ROOT))
ADB := $(if $(ANDROID_SDK),$(ANDROID_SDK)/platform-tools/adb,adb)
EMULATOR := $(if $(ANDROID_SDK),$(ANDROID_SDK)/emulator/emulator,emulator)
AVD ?=
GRADLE := cd android && ./gradlew
RELEASE_APK := build/android/app/outputs/apk/release/app-release.apk
DEBUG_APK := build/android/app/outputs/apk/debug/app-debug.apk
EMULATOR_LOG := build/android/emulator.log

PREVIEW_TOOLS := build/tools
PREVIEWS := build/previews
FROM ?= 0
TO ?= 36

.PHONY: help sim build-sim test fixtures android android-debug build-android build-android-debug \
        release-apk release tokens icons shader-constants levels blizzard blizzard-baked preview-tools preview preview-shiva session-shiva clean

help:
	@echo "make sim                  Run iOS on an available simulator (optional SIMULATOR=name or UDID)"
	@echo "make build-sim            Compile iOS for a simulator"
	@echo "make test                 Run iOS unit tests and check generated sources"
	@echo "make android              Run an optimized local Android build (optional AVD or ANDROID_SERIAL)"
	@echo "make android-debug        Run debuggable Android (optional AUTOSTART in seconds)"
	@echo "make build-android        Build an optimized APK signed with the local debug key"
	@echo "make build-android-debug  Build a debug APK"
	@echo "make release-apk          Build and verify a signed Android APK in build/releases/"
	@echo "make release              Build, push the branch and tag, and publish to GitHub"
	@echo "make preview-tools        Compile the macOS preview tools"
	@echo "make preview              Render an Aum session video to $(PREVIEWS)/aum.mp4"
	@echo "make preview-shiva        Render Kailash at rest to $(PREVIEWS)/kailash.mp4"
	@echo "make session-shiva        Render a Shiva session video to $(PREVIEWS)/shiva-session.mp4"
	@echo "make fixtures             Record shared choreography fixtures again after a visual change"
	@echo "make tokens icons shader-constants levels blizzard"
	@echo "make blizzard-baked      Render the composited Android snow switch (Metal and FFmpeg)"
	@echo "make clean                Remove compiled build output"

build-sim:
	@id=$$($(SIMULATOR_ID)) && $(XCODEBUILD) -destination "id=$$id" build

sim:
	@set -e; \
	id=$$($(SIMULATOR_ID)); \
	$(XCODEBUILD) -destination "id=$$id" build; \
	xcrun simctl boot "$$id" 2>/dev/null || true; \
	open -a Simulator --args -CurrentDeviceUDID "$$id"; \
	xcrun simctl bootstatus "$$id" -b >/dev/null; \
	xcrun simctl install "$$id" "$(SIM_APP)"; \
	xcrun simctl terminate "$$id" $(BUNDLE_ID) 2>/dev/null || true; \
	xcrun simctl launch "$$id" $(BUNDLE_ID) $(if $(AUTOSTART),-autostart $(AUTOSTART))

test:
	@id=$$($(SIMULATOR_ID)) && $(XCODEBUILD) -destination "id=$$id" test
	python3 tools/tokens.py --check
	python3 tools/shader_constants.py --check
	python3 tools/ios_icons.py --check

fixtures:
	@id=$$($(SIMULATOR_ID)) && TEST_RUNNER_RECORD_FIXTURES=1 $(XCODEBUILD) -destination "id=$$id" \
		test -only-testing:ChantTests/ChoreographyTests

tokens:
	python3 tools/tokens.py

ios/Shared/Theme/Tokens.swift: shared/theme/tokens.json tools/tokens.py
	python3 tools/tokens.py

icons:
	python3 tools/ios_icons.py

shader-constants:
	python3 tools/shader_constants.py

ios/Chant/Graphics/KindleConstants.h ios/Chant/Graphics/KailashConstants.h \
android/app/src/main/shaders/KindleConstants.glsl android/app/src/main/shaders/KailashConstants.glsl: \
shared/chant-assets/aum.json shared/chant-assets/kailash.json tools/shader_constants.py
	python3 tools/shader_constants.py

levels:
	python3 tools/voice_level.py

blizzard:
	python3 tools/blizzard_android.py

build-android:
	$(GRADLE) :app:assembleRelease -PsignReleaseWithDebugKey=true

build-android-debug:
	$(GRADLE) :app:assembleDebug

release-apk:
	python3 tools/android_release.py

release:
	python3 tools/android_release.py --publish

# Use the connected device or boot an installed AVD. Explicit selections work with multiple devices.
define android-run
	@set -e; \
	devices=$$("$(ADB)" devices | awk 'NR > 1 && $$2 == "device" {print $$1}'); \
	if [[ -n "$$ANDROID_SERIAL" ]]; then \
		"$(ADB)" get-state >/dev/null; \
	elif (( $$(wc -w <<<"$$devices") > 1 )); then \
		echo "Select a connected device with ANDROID_SERIAL."; exit 1; \
	elif [[ -z "$$devices" ]]; then \
		avd="$(AVD)"; \
		if [[ -z "$$avd" ]]; then \
			avds=$$("$(EMULATOR)" -list-avds); \
			if [[ -z "$$avds" || "$$avds" == *$$'\n'* ]]; then \
				echo "Start a device in Android Studio or select an installed emulator with AVD."; exit 1; \
			fi; \
			avd="$$avds"; \
		fi; \
		mkdir -p "$(dir $(EMULATOR_LOG))"; \
		nohup "$(EMULATOR)" -avd "$$avd" -gpu host >"$(EMULATOR_LOG)" 2>&1 & emulator=$$!; \
		booted() { [[ "$$("$(ADB)" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; }; \
		for (( second = 0; second < 180; second++ )); do \
			booted && break; \
			kill -0 $$emulator 2>/dev/null || break; \
			sleep 1; \
		done; \
		booted || { echo "Emulator boot failed. See $(EMULATOR_LOG)."; tail "$(EMULATOR_LOG)"; exit 1; }; \
	fi; \
	"$(ADB)" install -r "$(1)"; \
	"$(ADB)" shell am start -S -n $(BUNDLE_ID)/.MainActivity $(2)
endef

android: build-android
	$(call android-run,$(RELEASE_APK))

android-debug: build-android-debug
	$(call android-run,$(DEBUG_APK),$(if $(AUTOSTART),--ef autostart $(AUTOSTART)))

# The offline previews compile the same renderers as the app for macOS.
PREVIEW_SRC := tools/preview/main.swift tools/PreviewAudio.swift ios/Shared/Chant.swift \
               ios/Shared/Theme/InkPalette.swift ios/Shared/Theme/Tokens.swift ios/Shared/Theme/Fonts.swift \
               ios/Chant/Graphics/KindleLight.swift ios/Chant/Graphics/KindleRenderer.swift \
               ios/Chant/Graphics/MantraAtlas.swift ios/Chant/Graphics/AumTuning.swift \
               ios/Chant/Chant/ChantTimeline.swift ios/Chant/Animation/Easing.swift \
               ios/Chant/Theme/Ink.swift ios/Chant/UI/Components/CountLabel.swift ios/Chant/Theme/Stage.swift

MEDITATION_SRC := tools/meditation-preview/main.swift tools/PreviewAudio.swift ios/Chant/Graphics/KailashRenderer.swift \
                  ios/Chant/Graphics/KailashChoreography.swift ios/Chant/Graphics/KailashTuning.swift \
                  ios/Chant/Chant/ChantTimeline.swift ios/Chant/Animation/Easing.swift

BLIZZARD_SRC := tools/blizzard-bake/main.swift $(filter-out tools/preview/main.swift tools/meditation-preview/main.swift, $(sort $(PREVIEW_SRC) $(MEDITATION_SRC)))

$(PREVIEW_TOOLS)/blizzard-bake: $(BLIZZARD_SRC)
	@mkdir -p "$(@D)"
	swiftc -O -target $(shell uname -m)-apple-macos14 -o "$@" $(BLIZZARD_SRC)

blizzard-baked: $(PREVIEW_TOOLS)/blizzard-bake $(PREVIEW_TOOLS)/sky.metallib $(PREVIEW_TOOLS)/meditation.metallib
	$(PREVIEW_TOOLS)/blizzard-bake

$(PREVIEW_TOOLS)/preview: $(PREVIEW_SRC)
	@mkdir -p "$(@D)"
	swiftc -O -target $(shell uname -m)-apple-macos14 -o "$@" $(PREVIEW_SRC)

$(PREVIEW_TOOLS)/sky.metallib: ios/Chant/Graphics/Kindle.metal ios/Chant/Graphics/KindleConstants.h
	@mkdir -p "$(@D)"
	xcrun -sdk macosx metal -o "$@" "$<"

$(PREVIEW_TOOLS)/meditation-preview: $(MEDITATION_SRC)
	@mkdir -p "$(@D)"
	swiftc -O -target $(shell uname -m)-apple-macos14 -o "$@" $(MEDITATION_SRC)

$(PREVIEW_TOOLS)/meditation.metallib: ios/Chant/Graphics/Kailash.metal ios/Chant/Graphics/KailashConstants.h
	@mkdir -p "$(@D)"
	xcrun -sdk macosx metal -o "$@" "$<"

preview-tools: $(PREVIEW_TOOLS)/preview $(PREVIEW_TOOLS)/sky.metallib \
               $(PREVIEW_TOOLS)/meditation-preview $(PREVIEW_TOOLS)/meditation.metallib

preview: $(PREVIEW_TOOLS)/preview $(PREVIEW_TOOLS)/sky.metallib
	$(PREVIEW_TOOLS)/preview --from $(FROM) --to $(TO) --out $(PREVIEWS)/aum.mp4

preview-shiva: $(PREVIEW_TOOLS)/meditation-preview $(PREVIEW_TOOLS)/meditation.metallib
	$(PREVIEW_TOOLS)/meditation-preview --from $(FROM) --to $(TO) --out $(PREVIEWS)/kailash.mp4

session-shiva: $(PREVIEW_TOOLS)/meditation-preview $(PREVIEW_TOOLS)/meditation.metallib
	$(PREVIEW_TOOLS)/meditation-preview --session --fps 30 --from $(FROM) --to $(TO) --out $(PREVIEWS)/shiva-session.mp4

clean:
	rm -rf "$(DERIVED_DATA)" build/android "$(PREVIEW_TOOLS)"
