import { DurableObject } from 'cloudflare:workers';
import type { Env } from './index';
import { type IngestBatch, kstDay } from './events';

const KEEP_DAYS = 400;

export class HandonStats extends DurableObject<Env> {
  private sql: SqlStorage;
  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.sql.exec(`CREATE TABLE IF NOT EXISTS counts (
      day TEXT, ev TEXT, plat TEXT, ver TEXT, mode TEXT, game TEXT, k TEXT, n INTEGER,
      PRIMARY KEY (day, ev, plat, ver, mode, game, k))`);
    this.sql.exec(`CREATE TABLE IF NOT EXISTS devices (day TEXT, plat TEXT, ver TEXT, did TEXT, PRIMARY KEY (day, plat, did))`);
    this.sql.exec('CREATE INDEX IF NOT EXISTS devices_did ON devices (did, day)');
  }

  async ingest(batch: IngestBatch, now: number): Promise<void> {
    const day = kstDay(now);
    this.sql.exec('INSERT OR IGNORE INTO devices (day, plat, ver, did) VALUES (?, ?, ?, ?)', day, batch.plat, batch.ver, batch.did);
    for (const e of batch.events) {
      this.sql.exec(
        `INSERT INTO counts (day, ev, plat, ver, mode, game, k, n) VALUES (?, ?, ?, ?, ?, ?, ?, 1)
         ON CONFLICT (day, ev, plat, ver, mode, game, k) DO UPDATE SET n = n + 1`,
        day, e.e, batch.plat, batch.ver, e.mode, e.game, e.k,
      );
    }
    if (Math.random() < 0.02) {
      const cut = kstDay(now - KEEP_DAYS * 86400_000);
      this.sql.exec('DELETE FROM counts WHERE day < ?', cut);
      this.sql.exec('DELETE FROM devices WHERE day < ?', cut);
    }
  }

  async read(days: number, now: number) {
    const from = kstDay(now - (days - 1) * 86400_000), to = kstDay(now);
    const counts = this.sql.exec('SELECT day, ev, plat, ver, mode, game, k, n FROM counts WHERE day >= ? ORDER BY day', from).toArray();
    const devices = this.sql.exec('SELECT day, plat, ver, COUNT(*) AS n FROM devices WHERE day >= ? GROUP BY day, plat, ver ORDER BY day', from).toArray();
    // 다시 오는 비율: 기록에 처음 나온 날(그룹)별로 1일·7일·30일 뒤에 다시 켠 기기 수
    const retention = this.sql.exec(
      `WITH f AS (SELECT did, MIN(day) AS d0 FROM devices GROUP BY did)
       SELECT d0 AS day, COUNT(*) AS n,
         SUM(EXISTS(SELECT 1 FROM devices x WHERE x.did = f.did AND x.day = date(f.d0, '+1 day'))) AS d1,
         SUM(EXISTS(SELECT 1 FROM devices x WHERE x.did = f.did AND x.day = date(f.d0, '+7 day'))) AS d7,
         SUM(EXISTS(SELECT 1 FROM devices x WHERE x.did = f.did AND x.day = date(f.d0, '+30 day'))) AS d30
       FROM f WHERE d0 >= ? GROUP BY d0 ORDER BY d0`,
      from,
    ).toArray();
    return { counts, devices, retention, from, to };
  }
}
