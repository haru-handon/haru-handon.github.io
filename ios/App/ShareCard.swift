import SwiftUI
import UIKit

/// 오늘의 문구 공유 카드 (1080×1350, 인스타 4:5). 골드바 + 오늘의 문구(+광고로 받은 하나 더) + 앱 이름.
struct ShareCard: View {
    let date: Date
    let don: Int
    let fortune: Fortune
    let bonus: Fortune?

    static let size = CGSize(width: 360, height: 450)

    private var dateText: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ko_KR")
        f.dateFormat = "M월 d일 EEEE"
        return f.string(from: date)
    }

    var body: some View {
        let barHeight: CGFloat = bonus == nil ? 168 : 132
        VStack(spacing: 0) {
            Text("오늘의 재물운").font(.system(size: 11, weight: .semibold)).kerning(2.6).foregroundStyle(Palette.gold)
                .padding(.top, 30)
            Text(dateText).font(.system(size: 10.5)).foregroundStyle(Palette.muted).padding(.top, 4)

            Image(uiImage: GoldBarDrawing.image(don: don, height: barHeight, pitch: -8, shadow: true, scale: 3))
                .resizable().scaledToFit()
                .frame(height: barHeight * 1.2)
                .background(
                    // 둥글게 번지는 빛: 원 크기 = 그라디언트 끝 반지름의 두 배라 가장자리에서 완전히 사라진다
                    Circle()
                        .fill(RadialGradient(colors: [Palette.gold.opacity(0.28), .clear], center: .center, startRadius: 4, endRadius: barHeight * 0.85))
                        .frame(width: barHeight * 1.7, height: barHeight * 1.7)
                )
                .padding(.top, 10)

            line(fortune, size: bonus == nil ? 18 : 16.5, title: nil)
                .padding(.top, 8)
            if let b = bonus {
                Rectangle().fill(Palette.line).frame(width: 120, height: 1).padding(.top, 14)
                line(b, size: 15, title: "하나 더").padding(.top, 12)
            }

            Spacer(minLength: 10)
            HStack(spacing: 7) {
                Text("하루 한돈").font(.serif(13)).foregroundStyle(Palette.goldHi)
                Text("·").foregroundStyle(Palette.faint)
                Text("내 금고 \(don)돈").font(.system(size: 10.5, weight: .medium)).foregroundStyle(Palette.muted)
            }
            Text("haru-handon.ohsangplay.com").font(.system(size: 9.5)).foregroundStyle(Palette.faint)
                .padding(.top, 3).padding(.bottom, 22)
        }
        .frame(width: Self.size.width, height: Self.size.height)
        .background(
            LinearGradient(colors: [Color(hex: 0x1D1A14), Color(hex: 0x121214), Color(hex: 0x0C0C0E)], startPoint: .top, endPoint: .bottom)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 0).strokeBorder(
                LinearGradient(colors: [Palette.goldLo.opacity(0.9), Palette.goldLo.opacity(0.25)], startPoint: .top, endPoint: .bottom),
                lineWidth: 1
            ).padding(12)
        )
    }

    private func line(_ f: Fortune, size: CGFloat, title: String?) -> some View {
        VStack(spacing: 8) {
            HStack(spacing: 6) {
                if let title { Text(title).font(.system(size: 10.5, weight: .semibold)).foregroundStyle(Palette.gold) }
                CategoryChip(label: f.category.label)
            }
            Text(f.text).font(.serif(size)).lineSpacing(size * 0.38).multilineTextAlignment(.center)
                .foregroundStyle(Palette.text)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 36)
        }
    }

    @MainActor
    static func render(date: Date, don: Int, fortune: Fortune, bonus: Fortune?) -> UIImage? {
        let r = ImageRenderer(content: ShareCard(date: date, don: don, fortune: fortune, bonus: bonus))
        r.scale = 3
        return r.uiImage
    }
}

/// 시스템 공유 시트 (이미지 + 한 줄 소개)
enum ShareSheet {
    @MainActor
    static func present(image: UIImage, text: String) {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first,
              var top = scene.keyWindow?.rootViewController else { return }
        while let next = top.presentedViewController { top = next }
        let vc = UIActivityViewController(activityItems: [image, text], applicationActivities: nil)
        vc.completionWithItemsHandler = { type, done, _, _ in
            if done { Stats.shared.log("share_done", k: Self.target(type)) }
        }
        if let pop = vc.popoverPresentationController {
            pop.sourceView = top.view
            pop.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.maxY - 80, width: 1, height: 1)
        }
        top.present(vc, animated: true)
    }

    private static func target(_ t: UIActivity.ActivityType?) -> String {
        guard let raw = t?.rawValue else { return "other" }
        if raw.contains("kakao") { return "kakao" }
        if raw.contains("instagram") { return "instagram" }
        if t == .saveToCameraRoll { return "save" }
        if t == .message { return "message" }
        return "other"
    }
}
