import SwiftUI
import UserNotifications

@main
struct HaruHandonApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @StateObject private var model: HomeModel
    @Environment(\.scenePhase) private var scenePhase

    init() {
        #if DEBUG
        DebugScript.prepare()
        #endif
        _model = StateObject(wrappedValue: HomeModel())
    }

    var body: some Scene {
        WindowGroup {
            HomeView(model: model)
                .statusBarHidden(false)
                .onAppear {
                    model.refreshWidgets()
                    // 앱이 화면에 뜨자마자 추적 허용을 먼저 묻고, 답을 받은 뒤에 광고 SDK를 시작한다
                    if !DebugScript.capturing {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { Ads.shared.startAfterTrackingPrompt() }
                    }
                    #if DEBUG
                    DebugScript.run(model)
                    WidgetShots.renderIfRequested()
                    #endif
                }
                .onOpenURL { url in
                    // 위젯을 눌러 들어오면 haruhandon://widget
                    if url.host == "widget" { Stats.shared.entry = "widget" }
                }
                .onChange(of: scenePhase) { phase in
                    if phase == .active {
                        model.reload()
                        Reminders.shared.reschedule()
                        Stats.shared.onForeground()
                    } else if phase == .background {
                        Stats.shared.onBackground()
                    }
                }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = Reminders.shared
        // 광고 SDK는 추적 허용 질문이 끝난 뒤에 시작한다 (Ads.startAfterTrackingPrompt)
        return true
    }
}

#if !DEBUG
enum DebugScript { static let capturing = false }
#endif

#if DEBUG
/// 디버그 빌드 전용: 시뮬레이터에서 장면을 만들어 화면을 찍기 위한 순서
/// HANDON_SEED = dogam | nyang | full | streak7 | streak30,  HANDON_SCRIPT = open | bonus | dogam | flip | openclose | time
enum DebugScript {
    /// 시뮬레이터 캡처 중에는 추적 허용 창이 화면을 가리지 않게 묻지 않는다
    static var capturing: Bool { ProcessInfo.processInfo.environment["HANDON_SEED"] != nil }

    static func prepare() {
        let env = ProcessInfo.processInfo.environment
        if let seed = env["HANDON_SEED"] { HandonStore.shared.seed(seed) }
    }

    @MainActor
    static func run(_ m: HomeModel) {
        guard let script = ProcessInfo.processInfo.environment["HANDON_SCRIPT"] else { return }
        Task { @MainActor in
            func wait(_ s: Double) async { try? await Task.sleep(nanoseconds: UInt64(s * 1_000_000_000)) }
            await wait(2)
            switch script {
            case "open":
                m.openVault()
            case "bonus":
                m.openVault()
                await wait(16)
                m.askBonus()
                await wait(16)
                m.closeVault()
            case "dogam":
                m.dogamOpen = true
                await wait(4)
                m.dogamCategory = .bond
            case "openclose":
                m.openVault()
                await wait(10)
                m.closeVault()
            case "time":
                m.timeSheet = true
            case "flip":
                m.openVault()
                await wait(5)
                m.flipToken += 1
            default:
                break
            }
        }
    }
}
#endif
