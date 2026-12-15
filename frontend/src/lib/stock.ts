/** Pure stock-status helpers shared by warehouse visuals and mobile views. */
export type ShelfState = 'AVAILABLE' | 'PARTIAL' | 'FULL' | 'BLOCKED' | 'MAINTENANCE';

export function shelfState(status: string, occupied: number, capacity: number | null): ShelfState {
  if (status === 'BLOCKED') return 'BLOCKED';
  if (status === 'MAINTENANCE') return 'MAINTENANCE';
  if (capacity == null || capacity <= 0) return 'AVAILABLE';
  if (occupied <= 0) return 'AVAILABLE';
  if (occupied >= capacity) return 'FULL';
  return 'PARTIAL';
}

export function capacityPercent(occupied: number, capacity: number): number {
  if (capacity <= 0) return 0;
  return Math.min(100, Math.round((occupied / capacity) * 100));
}
