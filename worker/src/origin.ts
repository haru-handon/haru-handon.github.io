/** 화면 주소(Origin) 허용 목록. ALLOWED_ORIGINS는 쉼표로 나눈다. localhost는 포트가 달라도 허용. */
export function isAllowedOrigin(origin: string, env: { ALLOWED_ORIGINS?: string }): boolean {
  const allowed = (env.ALLOWED_ORIGINS ?? '').split(',').map((s) => s.trim()).filter(Boolean);
  return allowed.some(
    (entry) =>
      origin === entry ||
      ((entry.endsWith('://localhost') || entry.endsWith('://127.0.0.1')) && origin.startsWith(`${entry}:`)),
  );
}
