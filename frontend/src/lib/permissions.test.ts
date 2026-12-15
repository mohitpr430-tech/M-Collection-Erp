import { describe, expect, it } from 'vitest';
import { can, canAny } from './permissions';

describe('permission helpers', () => {
  it('superAdmin passes any check', () => {
    expect(can(undefined, true, 'USER_CREATE')).toBe(true);
    expect(canAny([], true, ['X', 'Y'])).toBe(true);
  });
  it('granted permission passes', () => {
    expect(can(['PRODUCT_VIEW', 'SKU_GENERATE'], false, 'SKU_GENERATE')).toBe(true);
  });
  it('missing permission fails', () => {
    expect(can(['PRODUCT_VIEW'], false, 'USER_CREATE')).toBe(false);
  });
  it('canAny requires at least one match', () => {
    expect(canAny(['A'], false, ['A', 'B'])).toBe(true);
    expect(canAny(['C'], false, ['A', 'B'])).toBe(false);
  });
  it('no session means no permission', () => {
    expect(can(undefined, false, 'PRODUCT_VIEW')).toBe(false);
  });
});
