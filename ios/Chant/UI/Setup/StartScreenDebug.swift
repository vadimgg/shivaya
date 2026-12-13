#if DEBUG
import SwiftUI

/// The start screen driven by debug launch arguments (DebugLaunch), as taps would, so a state can be reached and
/// screenshotted in the Simulator. Debug builds only; the views call in from one `.task` each.
extension SetupView {
    /// `-settings` opens Settings; `-counts` (and its arguments) drives the count panel; `-settingsEvery <s>` opens
    /// and closes Settings again and again; `-switchEvery <s>` changes chant again and again.
    func followDebugLaunch() async {
        let launch = DebugLaunch.current
        if launch.has(.settings) { setSettingsVisible(true) }
        if launch.has(.counts) { await debugCountPanel(launch) }
        if let s = launch.number("settingsEvery") {
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(s))
                guard !Task.isCancelled else { return }
                setSettingsVisible(!showsSettings)
            }
        }
        guard let s = launch.number("switchEvery") else { return }
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(s))
            guard !Task.isCancelled else { return }
            changeChant()
        }
    }

    /// Debug: opens the count panel, then (a beat apart, as taps would) chooses `-countsSelect <n>`, adds
    /// `-countsAdd <n>` on dials, sets dials (`-countsAdding`), removes the chosen count (`-countsRemove`), and closes
    /// it (`-countsClose`).
    private func debugCountPanel(_ launch: DebugLaunch) async {
        func beat() async { try? await Task.sleep(for: .seconds(1.5)) }
        await beat()
        openCountPanel()
        if let n = launch.number("countsSelect") {
            await beat()
            withAnimation(CountPanelMotion.glide) { session.plan.target = .finite(Int(n)) }
        }
        if let n = launch.number("countsAdd") {
            await beat()
            withAnimation(CountPanelMotion.dials) {
                countPanel = .setting(CountDraft(from: Int(n), places: session.plan.measure.places, for: .adding))
            }
            await beat()
            withAnimation(CountPanelMotion.glide) {
                session.plan.addChoice(Int(n))
                countPanel = .open
            }
        }
        if let n = launch.number("countsChangeTo"), let old = session.plan.target.count {
            await beat()
            withAnimation(CountPanelMotion.dials) {
                countPanel = .setting(CountDraft(from: Int(n), places: session.plan.measure.places,
                                                 for: .changing(old)))
            }
            await beat()
            withAnimation(CountPanelMotion.glide) {
                session.plan.changeChoice(old, to: Int(n))
                countPanel = .open
            }
        }
        if launch.has(.countsAdding) || launch.has(.countsChange) {
            await beat()
            let count = session.plan.target.count ?? 108
            let purpose: CountDraft.Purpose = launch.has(.countsChange) ? .changing(count) : .adding
            withAnimation(CountPanelMotion.dials) {
                countPanel = .setting(CountDraft(from: count, places: session.plan.measure.places, for: purpose))
            }
        }
        if launch.has(.countsRemove) {
            await beat()
            withAnimation(CountPanelMotion.glide) { session.plan.removeChoice() }
        }
        if launch.has(.countsClose) {
            await beat()
            countPanel = .closing
        }
    }
}

extension CountPanelView {
    /// `-countsSwipe <pt>` holds the reel mid-swipe, that far from where it began.
    func holdDebugSwipe(_ choices: [SessionPlan.Target], chosen: Int) async {
        guard let distance = DebugLaunch.current.number("countsSwipe") else { return }
        try? await Task.sleep(for: .seconds(1.5))
        turn(by: distance, choices, chosen: chosen)
    }
}
#endif
