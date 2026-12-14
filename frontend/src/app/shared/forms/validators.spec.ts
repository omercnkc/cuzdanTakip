import { FormControl } from '@angular/forms';
import { passwordValidators } from './validators';

/** Backend PasswordRules ile aynı kurallar: 8–72 karakter, harf + rakam, en fazla 72 byte (BCrypt). */
describe('passwordValidators', () => {
  const errors = (value: string) => new FormControl(value, passwordValidators).errors;

  it('geçerli şifreleri kabul eder (Türkçe harfler dahil)', () => {
    expect(errors('parola99')).toBeNull();
    expect(errors('Şifre1234')).toBeNull();
    expect(errors('ş'.repeat(35) + '12')).toBeNull(); // 37 karakter, tam 72 byte
  });

  it('kısa, rakamsız veya harfsiz şifreyi reddeder', () => {
    expect(errors('abc1')).toHaveProperty('minlength');
    expect(errors('abcdefgh')).toHaveProperty('passwordPattern');
    expect(errors('12345678')).toHaveProperty('passwordPattern');
  });

  it('karakter sınırına sığsa da 72 byte\'ı aşan şifreyi reddeder', () => {
    const value = 'ş'.repeat(40) + '1'; // 41 karakter, 81 byte

    expect(errors(value)).toEqual({ passwordBytes: true });
  });

  it('73 karakterlik ASCII şifrede hem karakter hem byte sınırı aşılır', () => {
    expect(errors('a1'.repeat(36) + 'b')).toMatchObject({ maxlength: expect.anything(), passwordBytes: true });
  });
});
