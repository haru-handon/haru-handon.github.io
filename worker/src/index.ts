import { HandonStats } from './stats';
import { parseBatch } from './events';
import { HttpError, json } from './http';
import { withoutPrefix } from './routing';
import { isAllowedOrigin } from './origin';

export { HandonStats };

export interface Env {
  STATS: DurableObjectNamespace<HandonStats>;
  ALLOWED_ORIGINS?: string;
  /** 기록 보기 비밀번호 (wrangler secret). 리포트 사이트의 KEY_HANDON과 같은 값 */
  STATS_KEY?: string;
}

function corsHeaders(request: Request, env: Env): Record<string, string> {
  const origin = request.headers.get('Origin');
  if (!origin || !isAllowedOrigin(origin, env)) return {};
  return {
    'Access-Control-Allow-Origin': origin,
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Access-Control-Max-Age': '86400',
    Vary: 'Origin',
  };
}

const statsStub = (env: Env) => env.STATS.get(env.STATS.idFromName('all'));

/** 사용 기록 받기. 앱은 text/plain으로 보낸다 (미리 묻기 없이). */
async function ingestEvents(request: Request, env: Env): Promise<Response> {
  const origin = request.headers.get('Origin');
  if (origin && !isAllowedOrigin(origin, env)) throw new HttpError(403, '허용되지 않은 주소예요');
  const text = await request.text();
  if (text.length > 16_000) throw new HttpError(413, '너무 커요');
  let body: unknown;
  try {
    body = JSON.parse(text);
  } catch {
    throw new HttpError(400, '요청 형식이 올바르지 않아요');
  }
  const batch = parseBatch(body);
  if (!batch) throw new HttpError(400, '요청 형식이 올바르지 않아요');
  if (batch.events.length) await statsStub(env).ingest(batch, Date.now());
  return new Response(null, { status: 204 });
}

/** 기록 보기 (비밀번호 필요) */
async function readStats(request: Request, env: Env, url: URL): Promise<Response> {
  if (!env.STATS_KEY) throw new HttpError(503, '기록 보기가 아직 준비되지 않았어요');
  if ((request.headers.get('Authorization') ?? '') !== `Bearer ${env.STATS_KEY}`) throw new HttpError(401, '비밀번호가 맞지 않아요');
  const days = Math.min(90, Math.max(1, Number(url.searchParams.get('days')) || 14));
  return json(await statsStub(env).read(days, Date.now()));
}

async function route(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  switch (`${request.method} ${url.pathname.replace(/\/+$/, '')}`) {
    case 'GET /api/health':
      return json({ ok: true });
    case 'POST /api/events':
      return ingestEvents(request, env);
    case 'GET /api/stats':
      return readStats(request, env, url);
    default:
      throw new HttpError(404, '없는 주소예요');
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    request = withoutPrefix(request);
    const cors = corsHeaders(request, env);
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
    let response: Response;
    try {
      response = await route(request, env);
    } catch (err) {
      if (err instanceof HttpError) response = json({ error: err.message }, err.status);
      else {
        console.error(err);
        response = json({ error: '잠시 후 다시 시도해 주세요' }, 500);
      }
    }
    for (const [k, v] of Object.entries(cors)) response.headers.set(k, v);
    return response;
  },
} satisfies ExportedHandler<Env>;
