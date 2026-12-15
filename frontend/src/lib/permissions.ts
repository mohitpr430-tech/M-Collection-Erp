/** Pure permission helpers (mirrors server-side rule: superAdmin bypasses). */
export function can(
  permissions: readonly string[] | undefined,
  superAdmin: boolean | undefined,
  code: string,
): boolean {
  return Boolean(superAdmin || (permissions ?? []).includes(code));
}

export function canAny(
  permissions: readonly string[] | undefined,
  superAdmin: boolean | undefined,
  codes: readonly string[],
): boolean {
  return Boolean(superAdmin || codes.some((c) => (permissions ?? []).includes(c)));
}
