import { describe, expect, it } from 'vitest';
import { formatInr, statusLabel } from './format';

describe('formatInr', () => {
  it('formats Indian grouping for lakhs', () => {
    expect(formatInr(4999)).toContain('4,999');
  });
  it('formats lakh grouping correctly', () => {
    // en-IN groups the first 3 digits, then 2s: 12,75,000
    expect(formatInr(1275000)).toContain('12,75,000');
  });
  it('renders dash for missing values', () => {
    expect(formatInr(null)).toBe('—');
    expect(formatInr(undefined)).toBe('—');
    expect(formatInr('')).toBe('—');
  });
});

describe('statusLabel', () => {
  it('humanizes snake-case statuses', () => {
    expect(statusLabel('AWAITING_REVIEW')).toBe('AWAITING REVIEW');
  });
});
