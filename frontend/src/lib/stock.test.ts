import { describe, expect, it } from 'vitest';
import { shelfState, capacityPercent } from './stock';

describe('shelfState', () => {
  it('blocked/maintenance win over occupancy', () => {
    expect(shelfState('BLOCKED', 10, 24)).toBe('BLOCKED');
    expect(shelfState('MAINTENANCE', 10, 24)).toBe('MAINTENANCE');
  });
  it('empty shelves and unconfigured capacity are AVAILABLE', () => {
    expect(shelfState('ACTIVE', 0, 24)).toBe('AVAILABLE');
    expect(shelfState('ACTIVE', 0, null)).toBe('AVAILABLE');
    expect(shelfState('ACTIVE', 12, null)).toBe('AVAILABLE');
  });
  it('partial vs full by occupied/capacity', () => {
    expect(shelfState('ACTIVE', 12, 24)).toBe('PARTIAL');
    expect(shelfState('ACTIVE', 24, 24)).toBe('FULL');
    expect(shelfState('ACTIVE', 30, 24)).toBe('FULL');
  });
});

describe('capacityPercent', () => {
  it('clamps to 100 and handles zero capacity', () => {
    expect(capacityPercent(12, 24)).toBe(50);
    expect(capacityPercent(30, 24)).toBe(100);
    expect(capacityPercent(5, 0)).toBe(0);
  });
});
