import Foundation
import UserNotifications

/// 매일 정한 시간(기본 아침 8시) "오늘의 금 1돈이 도착했어요" 알림. 연속 보너스 날엔 그날 받을 금을 알려 준다.
/// 반복 알림 대신 앞으로 7일치를 예약하고, 앱을 열 때마다 다시 예약한다 (오늘 이미 열었으면 오늘 것은 뺀다).
final class Reminders: NSObject, UNUserNotificationCenterDelegate {
    static let shared = Reminders()

    private let days = 7
    private let prefix = "daily-gold-"

    func ask() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
            Task { @MainActor in Stats.shared.log("notif_ask", k: granted ? "granted" : "denied") }
            if granted { DispatchQueue.main.async { self.reschedule() } }
        }
    }

    func reschedule() {
        let center = UNUserNotificationCenter.current()
        let store = HandonStore.shared
        let openedToday = store.attendedToday()
        let streak = store.streak()
        let on = store.notifyOn, hour = store.notifyHour, minute = store.notifyMinute
        center.getNotificationSettings { settings in
            center.removePendingNotificationRequests(withIdentifiers: (0...self.days).map { self.prefix + String($0) })
            guard on, settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
            let cal = Calendar.current
            let now = Date()
            for i in 0...self.days {
                guard let day = cal.date(byAdding: .day, value: i, to: now),
                      let fire = cal.date(bySettingHour: hour, minute: minute, second: 0, of: day) else { continue }
                // 매일 이어서 열면 그날이 연속 며칠째인지 → 보너스 날이면 받을 금을 알려 준다
                let dayN = openedToday ? streak + i : streak + i + 1
                let extra = streakExtra(dayN)
                let content = UNMutableNotificationContent()
                content.title = "하루 한돈"
                content.body = extra > 0
                    ? "연속 \(dayN)일째! 오늘은 금 \(1 + extra)돈이 도착했어요. 금고를 열어 보세요."
                    : "오늘의 금 1돈이 도착했어요. 금고를 열어 보세요."
                content.sound = .default
                if i == 0 && (openedToday || fire <= now) { continue }
                if fire <= now { continue }
                let comps = cal.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
                let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
                center.add(UNNotificationRequest(identifier: self.prefix + String(i), content: content, trigger: trigger))
            }
        }
    }

    // 앱을 보고 있을 때는 알림을 띄우지 않는다
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([])
    }

    // 알림을 눌러 들어오면 사용 기록에 notif로 남긴다
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        Task { @MainActor in Stats.shared.entry = "notif" }
        completionHandler()
    }
}
