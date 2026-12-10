import { safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  it.each([
    ['/expenses?ay=2026-12', '/expenses?ay=2026-12'],
    ['/groups/5', '/groups/5'],
  ])('uygulama içi yol kabul edilir: %s', (value, expected) => {
    expect(safeReturnUrl(value)).toBe(expected);
  });

  it.each([null, undefined, '', 'https://evil.com', '//evil.com', '/\\evil.com', 'javascript:alert(1)', '/login', '/register?x=1'])(
    'güvensiz veya döngü yaratan değer reddedilir: %s',
    (value) => {
      expect(safeReturnUrl(value)).toBe('/dashboard');
    },
  );
});
