import { barWidth } from './budget.models';

describe('barWidth', () => {
  it.each([
    [0, 0],
    [65, 65],
    [99.9, 99.9],
    [100, 100],
    [120, 100],
    [-5, 0],
  ])('%d → %d', (percent, width) => {
    expect(barWidth(percent)).toBe(width);
  });
});
