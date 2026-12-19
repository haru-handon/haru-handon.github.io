/**
 * 사용 기록(익명). 날짜별 횟수만 쌓는다. 출석 날짜·모은 문구 같은 기기 안 기록은 보내지 않는다.
 * 기기마다 앱이 만든 무작위 번호(did)는 "하루에 몇 대가 썼는지", "다시 왔는지" 세는 데만 쓴다.
 * 칸 이름(mode, game, k)은 리포트 사이트 공통 형식(오늘도 당구)에 맞춘다.
 */
export const EVENTS = [
  'open', // 앱을 켬 (mode: 처음 켠 뒤 지난 기간 d0/d1/d2-6/w1-3/m1+, k: icon/widget/notif)
  'game_start', // 금고 문을 누름 (mode: new=오늘 처음 / again=이미 받은 날)
  'game_end', // 오늘의 금 1돈 받음 (k: 받은 뒤 모은 금 구간 1/2-9/10-29/30-99/100+)
  'streak', // 금을 받은 날 연속 일수 (k: 1/2/3-6/7-13/14-29/30+)
  'comeback', // 며칠 쉬다가 다시 받음 (k: 쉰 날 1/2-6/7-29/30+)
  'streak_bonus', // 연속 보너스 날 받은 금 (k: 2=7의 배수 날 / 5=30의 배수 날)
  'medal', // 연속 출석 표창을 처음 받음 (k: 7/30/100/500/1000)
  'notif_time', // 알림 시간을 바꿈 (k: HH:MM 또는 off)
  'fortune', // 문구를 받음 (mode: daily/bonus, k: new/dup)
  'label', // 카테고리 문구를 다 모아 라벨 받음 (k: money/luck/bond/steady/ease)
  'nyang', // 10돈(1냥) 단위 축하 (k: 냥 수 1~9, 10 이상은 10+)
  'tier_up', // 금고 단계가 올라감 (k: 1=황동 2=금빛 3=황금)
  'vault_close', // 금괴 넣기
  'bar_tap', // 골드바를 톡 침 — 금고를 열 때마다 한 번만
  'bar_flip', // 골드바를 돌려 뒷면을 봄 — 금고를 열 때마다 한 번만
  'dogam_open', // 문구 도감 열기 (mode: head=위 버튼 / foot=아래 버튼)
  'dogam_cat', // 도감에서 카테고리를 눌러 봄 (k: money/luck/bond/steady/ease)
  'sound', // 소리 켜고 끄기 (k: on/off)
  'notif_ask', // 알림 허용 물음 결과 (k: granted/denied)
  'session', // 한 번 켜서 쓴 시간 (k: lt10s/10-30s/30-60s/1-3m/3m+) — 화면을 벗어날 때
  'share_click', // 공유 버튼 누름 (k: daily=오늘 문구만 / both=하나 더까지)
  'share_done', // (iOS) 공유를 끝냄 (k: kakao/instagram/message/save/other)
  'reward_offer', // 보상형 버튼이 보임 (하루 한 번만 셈)
  'reward_click', // 보상형 버튼을 누름
  'reward_notready', // 광고를 불러오지 못함
  'reward_done', // 끝까지 보고 문구를 하나 더 받음
  'reward_skip', // 중간에 닫음
  'st_att', // (iOS) 추적 허용 상태 (k: authorized/denied/restricted/notDetermined) — 하루 한 번
  'st_notif', // 알림 허용 상태 (k: on/off/unset) — 하루 한 번
  'st_widget', // 홈·잠금 화면 위젯 개수 (k: 0/1/2/3+) — 하루 한 번
  'st_theme', // 다크 모드 (k: dark/light) — 하루 한 번
  'st_don', // 모은 금 구간 (k: 0/1-9/10-29/30-99/100+) — 하루 한 번
  'st_dogam', // 모은 문구 수 구간 (k: 0-9/10-19/20-39/40-59/60) — 하루 한 번
  'st_labels', // 받은 라벨 수 (k: 0~5) — 하루 한 번
  'st_sound', // 소리 설정 (k: on/off) — 하루 한 번
] as const;
export type EventName = (typeof EVENTS)[number];
const EVENT_SET = new Set<string>(EVENTS);
export const MAX_EVENTS = 60;

export interface IngestEvent {
  e: EventName;
  mode: string;
  game: string;
  k: string;
}
export interface IngestBatch {
  did: string;
  plat: string;
  ver: string;
  events: IngestEvent[];
}

const dim = (v: unknown, max = 16): string => (typeof v === 'string' && /^[A-Za-z0-9._-]*$/.test(v) ? v.slice(0, max) : '');

/** 들어온 기록을 검사한다. 모르는 이름·이상한 값은 버린다. */
export function parseBatch(body: unknown): IngestBatch | null {
  if (!body || typeof body !== 'object') return null;
  const b = body as Record<string, unknown>;
  const did = dim(b.did, 40);
  const plat = ['ios', 'android', 'web'].includes(b.plat as string) ? (b.plat as string) : '';
  if (!did || !plat || !Array.isArray(b.ev)) return null;
  const events: IngestEvent[] = [];
  for (const raw of b.ev.slice(0, MAX_EVENTS)) {
    if (!raw || typeof raw !== 'object') continue;
    const r = raw as Record<string, unknown>;
    if (typeof r.e !== 'string' || !EVENT_SET.has(r.e)) continue;
    events.push({ e: r.e as EventName, mode: dim(r.mode), game: dim(r.game, 4), k: dim(r.k) });
  }
  return { did, plat, ver: dim(b.ver) || '?', events };
}

/** 한국 시간 날짜 (YYYY-MM-DD) */
export function kstDay(now: number): string {
  return new Date(now + 9 * 3600_000).toISOString().slice(0, 10);
}
