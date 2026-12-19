import SwiftUI

/* ---------- 연속 출석: 다음 보너스 안내 ---------- */

/// "2일 뒤 +1돈" / "내일 +1돈" / "오늘 +4돈"
struct StreakHint: View {
    let days: Int
    let extra: Int

    var body: some View {
        let when = days == 0 ? "오늘" : days == 1 ? "내일" : "\(days)일 뒤"
        let near = days <= 1
        Text("\(when) +\(extra)돈")
            .font(.system(size: 10, weight: .semibold))
            .foregroundStyle(near ? Palette.goldHi : Palette.gold)
            .padding(.horizontal, 6).padding(.vertical, 1)
            .background(Palette.gold.opacity(near ? 0.18 : 0.08), in: RoundedRectangle(cornerRadius: 8))
    }
}

/* ---------- 연속 출석 표창 리벳 (금고 문 오른쪽 위) ---------- */

struct VaultMedals: View {
    let medals: [Int]
    let fresh: Int?

    var body: some View {
        // 왼쪽 라벨처럼 세로로 쌓는다 (다섯 개가 가로로 서면 다이얼 표시에 닿는다)
        VStack(spacing: 3) {
            ForEach(medals, id: \.self) { Rivet(days: $0, fresh: $0 == fresh) }
        }
    }
}

struct Rivet: View {
    let days: Int
    let fresh: Bool
    @State private var shown = false

    /// 표창 색: 7 은 · 30 금 · 100 빛나는 금 · 500 홍금 · 1000 백금
    private var look: (fill: [Color], rim: Color, text: Color, glow: Color?) {
        switch days {
        case 7: return ([Color(hex: 0xF4F6F8), Color(hex: 0xB9BEC5), Color(hex: 0x6F757D)], Color(hex: 0x5B626B), Color(hex: 0x3A3F46), nil)
        case 30: return ([Color(hex: 0xFFF3C4), Color(hex: 0xE2B24A), Color(hex: 0x8A6316)], Color(hex: 0x6E4E12), Color(hex: 0x5A3D08), nil)
        case 100: return ([Color(hex: 0xFFF8D8), Color(hex: 0xF0C24E), Color(hex: 0x9A6E14)], Color(hex: 0x7A5612), Color(hex: 0x5A3D08), Color(hex: 0xFBE7A6))
        case 500: return ([Color(hex: 0xFFE6DA), Color(hex: 0xE39A7C), Color(hex: 0x8E4A35)], Color(hex: 0x7A3C28), Color(hex: 0x4E2216), Color(hex: 0xF6C1A8))
        default: return ([Color(hex: 0xFFFFFF), Color(hex: 0xDDE7EE), Color(hex: 0x8C9BA8)], Color(hex: 0x66727E), Color(hex: 0x2E3A46), Color(hex: 0xE8F4FF))
        }
    }

    var body: some View {
        let l = look
        let big = days >= 100
        let d: CGFloat = big ? 23 : 19
        let inner = l.glow == nil ? d : d - 4
        ZStack {
            if let g = l.glow { Circle().fill(g.opacity(0.28)).frame(width: d, height: d) }
            Circle()
                .fill(RadialGradient(colors: l.fill, center: .init(x: 0.38, y: 0.32), startRadius: 0, endRadius: inner * 0.62))
                .overlay(Circle().stroke(l.rim, lineWidth: 1))
                .frame(width: inner, height: inner)
            Text(verbatim: String(days))
                .font(.serif(days >= 1000 ? 6.5 : big ? 7.5 : 8))
                .foregroundStyle(l.text)
        }
        .frame(width: d, height: d)
        .scaleEffect(fresh && !shown ? 1.8 : 1)
        .opacity(fresh && !shown ? 0 : 1)
        .onAppear {
            guard fresh else { return }
            withAnimation(.spring(response: 0.45, dampingFraction: 0.5)) { shown = true }
        }
    }
}

/* ---------- 알림 시간 ---------- */

func timeLabel(_ h: Int, _ m: Int) -> String {
    let ampm = h < 12 ? "오전" : "오후"
    let hh = h % 12 == 0 ? 12 : h % 12
    return m == 0 ? "\(ampm) \(hh)시" : "\(ampm) \(hh)시 \(m)분"
}

struct NotifyTimeSheet: View {
    @ObservedObject var model: HomeModel

    private static let choices: [(Int, Int)] = [(6, 0), (6, 30), (7, 0), (7, 30), (8, 0), (8, 30), (9, 0), (10, 0), (12, 0), (18, 0), (20, 0), (22, 0)]

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.black.opacity(0.55).ignoresSafeArea()
                .onTapGesture { model.timeSheet = false }
            VStack(alignment: .leading, spacing: 0) {
                Text("알림 시간").font(.serif(17)).foregroundStyle(Palette.goldHi)
                Text("매일 이 시간에 오늘의 금이 도착했다고 알려 드려요. 연속 보너스 날엔 그날 받을 금도 알려 드려요.")
                    .font(.system(size: 12)).foregroundStyle(Palette.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 4)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                    ForEach(Self.choices.indices, id: \.self) { i in
                        let (h, m) = Self.choices[i]
                        let sel = model.notifyOn && model.notifyHour == h && model.notifyMinute == m
                        Button { model.pickNotifyTime(h, m) } label: {
                            Text(String(format: "%d:%02d", h, m))
                                .font(.system(size: 14, weight: sel ? .heavy : .medium))
                                .foregroundStyle(sel ? Color(hex: 0x2A1C04) : Palette.text)
                                .frame(maxWidth: .infinity, minHeight: 40)
                                .background(sel ? Palette.gold : Color.white.opacity(0.04), in: RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(sel ? Palette.gold : Palette.line, lineWidth: 1))
                        }
                    }
                }
                .padding(.top, 14)
                Button(action: model.turnOffNotify) {
                    Text(model.notifyOn ? "알림 끄기" : "알림 꺼져 있어요")
                        .font(.system(size: 13))
                        .foregroundStyle(model.notifyOn ? Palette.muted : Palette.faint)
                        .frame(maxWidth: .infinity, minHeight: 42)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Palette.line, lineWidth: 1))
                }
                .padding(.top, 12)
            }
            .padding(.horizontal, 22).padding(.top, 18).padding(.bottom, 26)
            .background(
                UnevenRoundedRectangle(topLeadingRadius: 20, topTrailingRadius: 20)
                    .fill(Palette.panel)
                    .overlay(UnevenRoundedRectangle(topLeadingRadius: 20, topTrailingRadius: 20).stroke(Palette.line, lineWidth: 1))
                    .ignoresSafeArea(edges: .bottom)
            )
            .transition(.move(edge: .bottom))
        }
    }
}
