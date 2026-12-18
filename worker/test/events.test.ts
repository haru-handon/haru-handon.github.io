import { describe, expect, it } from 'vitest';
import { kstDay, parseBatch, MAX_EVENTS } from '../src/events';
import { isAllowedOrigin } from '../src/origin';
import { stripPathPrefix } from '../src/routing';

describe('사용 기록 검사', () => {
  it('정상 기록을 받는다', () => {
    const b = parseBatch({ did: 'abc123', plat: 'ios', ver: '1.1.0-4', ev: [{ e: 'game_start', mode: 'new', k: '' }, { e: 'st_att', k: 'denied' }] });
    expect(b?.events).toEqual([
      { e: 'game_start', mode: 'new', game: '', k: '' },
      { e: 'st_att', mode: '', game: '', k: 'denied' },
    ]);
  });
  it('모르는 이름·글자(문구 같은 내용)는 버린다', () => {
    const b = parseBatch({ did: 'abc', plat: 'web', ver: '<x>', ev: [{ e: 'hack' }, { e: 'open', k: '부자 되세요' }, 'x'] });
    expect(b?.ver).toBe('?');
    expect(b?.events).toEqual([{ e: 'open', mode: '', game: '', k: '' }]);
  });
  it('기기 번호·플랫폼이 없으면 받지 않는다', () => {
    expect(parseBatch({ plat: 'ios', ev: [] })).toBeNull();
    expect(parseBatch({ did: 'a', plat: 'pc', ev: [] })).toBeNull();
  });
  it('한 번에 너무 많이 보내면 잘라서 받는다', () => {
    const b = parseBatch({ did: 'a', plat: 'android', ev: Array.from({ length: 200 }, () => ({ e: 'open' })) });
    expect(b?.events.length).toBe(MAX_EVENTS);
  });
  it('날짜는 한국 시간 기준', () => {
    expect(kstDay(Date.UTC(2026, 11, 1, 15, 30))).toBe('2026-12-02');
  });
  it('앱 화면 주소를 허용한다', () => {
    const env = { ALLOWED_ORIGINS: 'https://appassets.androidplatform.net,null,http://localhost' } as never;
    expect(isAllowedOrigin('https://appassets.androidplatform.net', env)).toBe(true);
    expect(isAllowedOrigin('null', env)).toBe(true);
    expect(isAllowedOrigin('http://localhost:8080', env)).toBe(true);
    expect(isAllowedOrigin('https://evil.example', env)).toBe(false);
  });
  it('/handon 앞부분을 뗀다', () => {
    expect(stripPathPrefix('/handon/api/events')).toBe('/api/events');
  });
});
