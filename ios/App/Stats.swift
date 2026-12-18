import Foundation
import UIKit
import UserNotifications
import WidgetKit
import AppTrackingTransparency

/// 익명 사용 기록. 리포트 사이트(report.ohsangplay.com)에서 날짜별 횟수로만 본다.
/// - 기기 번호는 앱이 만든 무작위 값 (광고 ID·IDFV 아님). App Group이 아닌 앱 자체 UserDefaults에 둔다.
/// - 출석 날짜, 받은 문구 내용 같은 건 보내지 않는다. 이벤트 이름과 짧은 구간 값만.
/// - 모아 두었다가 30초마다, 화면을 벗어날 때 보낸다. 디버그 빌드는 보내지 않는다.
/// 이벤트 목록은 worker/src/events.ts, 안드로이드 stats/Stats.kt 와 맞춘다.
@MainActor
final class Stats {
    static let shared = Stats()

    private let endpoint = URL(string: "https://api.ohsangplay.com/handon/api/events")!
    private let defaults = UserDefaults.standard
    private let maxQueue = 200
    private var queue: [[String: String]] = []
    private var onceKeys = Set<String>()
    private var sessionStart: Date?
    private var timer: Timer?
    /// 이번에 어디서 들어왔나 (icon / widget / notif). 화면에 나올 때 한 번 쓰고 icon으로 돌린다
    var entry = "icon"

    private var enabled: Bool {
        #if DEBUG
        return false
        #else
        return true
        #endif
    }

    private var deviceId: String {
        if let id = defaults.string(forKey: "stats_did") { return id }
        let id = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(24))
        defaults.set(id, forKey: "stats_did")
        return id
    }

    private var version: String {
        let info = Bundle.main.infoDictionary
        let v = info?["CFBundleShortVersionString"] as? String ?? "?"
        let b = info?["CFBundleVersion"] as? String ?? "?"
        return "\(v)-\(b)"
    }

    func log(_ e: String, mode: String = "", k: String = "") {
        if queue.count >= maxQueue { queue.removeFirst() }
        queue.append(["e": e, "mode": mode, "k": k])
    }

    /// 금고를 열 때마다 한 번만 세는 이벤트 (bar_tap, bar_flip)
    func logOncePer(_ scope: String, _ e: String) {
        if onceKeys.insert("\(scope):\(e)").inserted { log(e) }
    }

    func resetOnce(_ scope: String) {
        onceKeys = onceKeys.filter { !$0.hasPrefix("\(scope):") }
    }

    /// 하루 한 번만 세는 이벤트 (reward_offer)
    func logOncePerDay(_ e: String) {
        let key = "stats_day_\(e)", today = HandonStore.key(Date())
        guard defaults.string(forKey: key) != today else { return }
        defaults.set(today, forKey: key)
        log(e)
    }

    /* ---------- 화면에 나오고 들어갈 때 ---------- */

    func onForeground() {
        guard sessionStart == nil else { return }
        sessionStart = Date()
        // 위젯·알림으로 들어온 표시(onOpenURL, 알림 응답)가 먼저 도착하도록 잠깐 기다린다
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            self.log("open", mode: self.tenure(), k: self.entry)
            self.entry = "icon"
            self.dailyState()
        }
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 30, repeats: true) { _ in
            Task { @MainActor in Stats.shared.flush() }
        }
    }

    func onBackground() {
        timer?.invalidate()
        timer = nil
        if let start = sessionStart {
            let s = Date().timeIntervalSince(start)
            log("session", k: s < 10 ? "lt10s" : s < 30 ? "10-30s" : s < 60 ? "30-60s" : s < 180 ? "1-3m" : "3m+")
            sessionStart = nil
        }
        flush(background: true)
    }

    private func tenure() -> String {
        let store = HandonStore.shared
        let today = HandonStore.key(Date())
        let first: String
        if let saved = defaults.string(forKey: "stats_first_day") {
            first = saved
        } else {
            first = store.days().min() ?? today
            defaults.set(first, forKey: "stats_first_day")
        }
        let d = Self.daysBetween(first, today)
        switch d {
        case ...0: return "d0"
        case 1: return "d1"
        case 2..<7: return "d2-6"
        case 7..<28: return "w1-3"
        default: return "m1+"
        }
    }

    private func dailyState() {
        let today = HandonStore.key(Date())
        guard defaults.string(forKey: "stats_st_day") != today else { return }
        defaults.set(today, forKey: "stats_st_day")
        let store = HandonStore.shared

        let att: String
        switch ATTrackingManager.trackingAuthorizationStatus {
        case .authorized: att = "authorized"
        case .denied: att = "denied"
        case .restricted: att = "restricted"
        default: att = "notDetermined"
        }
        log("st_att", k: att)
        let dark = UIScreen.main.traitCollection.userInterfaceStyle == .dark
        log("st_theme", k: dark ? "dark" : "light")
        log("st_don", k: Self.donBucket(store.totalDon(), zero: true))
        log("st_dogam", k: Self.dogamBucket(store.collectedCount()))
        log("st_labels", k: String(store.completedCategories().count))
        log("st_sound", k: store.soundOn ? "on" : "off")

        UNUserNotificationCenter.current().getNotificationSettings { s in
            let k: String
            switch s.authorizationStatus {
            case .authorized, .provisional, .ephemeral: k = "on"
            case .denied: k = "off"
            default: k = "unset"
            }
            Task { @MainActor in Stats.shared.log("st_notif", k: k) }
        }
        WidgetCenter.shared.getCurrentConfigurations { result in
            let n = (try? result.get())?.count ?? 0
            Task { @MainActor in Stats.shared.log("st_widget", k: n >= 3 ? "3+" : String(n)) }
        }
    }

    /* ---------- 보내기 ---------- */

    func flush(background: Bool = false) {
        guard !queue.isEmpty else { return }
        let batch = Array(queue.prefix(60))
        queue.removeFirst(batch.count)
        guard enabled else { return }
        let body: [String: Any] = ["did": deviceId, "plat": "ios", "ver": version, "ev": batch]
        guard let data = try? JSONSerialization.data(withJSONObject: body) else { return }
        var req = URLRequest(url: endpoint, timeoutInterval: 10)
        req.httpMethod = "POST"
        req.setValue("text/plain; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.httpBody = data

        var task = UIBackgroundTaskIdentifier.invalid
        if background {
            task = UIApplication.shared.beginBackgroundTask { UIApplication.shared.endBackgroundTask(task) }
        }
        URLSession.shared.dataTask(with: req) { _, response, error in
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            // 400대는 다시 보내도 같으니 버린다. 연결 실패·500대만 다시 넣는다
            let failed = error != nil || code >= 500 || code == 0
            Task { @MainActor in
                let s = Stats.shared
                if failed && s.queue.count + batch.count <= s.maxQueue { s.queue.insert(contentsOf: batch, at: 0) }
                if task != .invalid { UIApplication.shared.endBackgroundTask(task) }
            }
        }.resume()
    }

    /* ---------- 구간 ---------- */

    static func daysBetween(_ a: String, _ b: String) -> Int {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "UTC")
        f.dateFormat = "yyyy-MM-dd"
        guard let da = f.date(from: a), let db = f.date(from: b) else { return 0 }
        return Int((db.timeIntervalSince(da) / 86400).rounded())
    }

    /// zero=true: 하루 상태용 (0/1-9/…), false: 받은 직후용 (1/2-9/…)
    static func donBucket(_ don: Int, zero: Bool = false) -> String {
        switch don {
        case ...0: return "0"
        case 1..<10: return zero ? "1-9" : (don == 1 ? "1" : "2-9")
        case 10..<30: return "10-29"
        case 30..<100: return "30-99"
        default: return "100+"
        }
    }

    static func streakBucket(_ n: Int) -> String {
        switch n {
        case ...1: return "1"
        case 2: return "2"
        case 3..<7: return "3-6"
        case 7..<14: return "7-13"
        case 14..<30: return "14-29"
        default: return "30+"
        }
    }

    static func gapBucket(_ d: Int) -> String {
        switch d {
        case ...1: return "1"
        case 2..<7: return "2-6"
        case 7..<30: return "7-29"
        default: return "30+"
        }
    }

    static func dogamBucket(_ n: Int) -> String {
        switch n {
        case ..<10: return "0-9"
        case 10..<20: return "10-19"
        case 20..<40: return "20-39"
        case 40..<60: return "40-59"
        default: return "60"
        }
    }
}

extension Category {
    var statsKey: String {
        switch self {
        case .money: return "money"
        case .luck: return "luck"
        case .bond: return "bond"
        case .steady: return "steady"
        case .ease: return "ease"
        }
    }
}
