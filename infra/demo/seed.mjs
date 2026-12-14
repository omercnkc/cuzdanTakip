#!/usr/bin/env node
// Cüzdan Takip — sunum için demo verisi (GOREVLER 8.4).
//
// Veriyi SQL ile değil, herkese açık API üzerinden yükler: böylece servisler arası kimlikler,
// RabbitMQ olayları (grup harcaması → kişisel gider, bütçe uyarısı → bildirim) ve iş kuralları
// gerçek kullanımdaki gibi çalışır. Bağımlılığı yoktur (Node 22+ fetch).
//
// Çalıştırma:
//   docker compose --profile dev up -d            (demo-seed servisi bir kez çalışıp çıkar)
//   API_URL=http://localhost:8080 node infra/demo/seed.mjs   (yerel geliştirme)
//
// Ortam değişkenleri:
//   API_URL        gateway adresi (varsayılan http://localhost:8080)
//   DEMO_PASSWORD  demo kullanıcıların şifresi (varsayılan Demo12345)
//
// Tekrar çalıştırmak güvenlidir: var olan kullanıcıya giriş yapar; işlemi olan kullanıcının kişisel
// verisine, "Ev Arkadaşları" grubu varsa grup verisine dokunmaz.

const API_URL = (process.env.API_URL ?? 'http://localhost:8080').replace(/\/$/, '');
const PASSWORD = process.env.DEMO_PASSWORD || 'Demo12345';
const GROUP_NAME = 'Ev Arkadaşları';
const TRIP_NAME = 'Kaş Tatili';

const USERS = {
  ayse: { firstName: 'Ayşe', lastName: 'Yılmaz', email: 'ayse@demo.local' },
  mehmet: { firstName: 'Mehmet', lastName: 'Kaya', email: 'mehmet@demo.local' },
  zeynep: { firstName: 'Zeynep', lastName: 'Demir', email: 'zeynep@demo.local' },
};

// ---------------------------------------------------------------- HTTP

class ApiError extends Error {
  constructor(method, path, status, body) {
    super(`${method} ${path} → ${status} ${typeof body === 'string' ? body : JSON.stringify(body)}`);
    this.status = status;
    this.body = body;
  }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function api(method, path, { token, body } = {}) {
  for (let attempt = 1; ; attempt++) {
    const res = await fetch(API_URL + path, {
      method,
      headers: {
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...(token && { Authorization: `Bearer ${token}` }),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    // Giriş/kayıt uçları IP başına dakikada 10 istekle sınırlı: kova dolana kadar bekle
    if (res.status === 429 && attempt <= 5) {
      const wait = Number(res.headers.get('retry-after')) || 7;
      console.log(`  … istek sınırı, ${wait} sn bekleniyor`);
      await sleep(wait * 1000);
      continue;
    }
    // Yeni açılan servisler birbirini Eureka'dan ~30 sn içinde görür; o arada Feign çağrısı 503 döner
    // (işlem geri alınır). Kısa aralıkla yeniden dene.
    if (res.status === 503 && attempt <= 12) {
      console.log(`  … ${path} henüz hazır değil (503), 5 sn sonra tekrar`);
      await sleep(5000);
      continue;
    }
    const text = await res.text();
    let data = text;
    try { data = text ? JSON.parse(text) : null; } catch { /* düz metin */ }
    if (!res.ok) throw new ApiError(method, path, res.status, data);
    return data;
  }
}

async function waitForServices() {
  const pings = ['auth', 'budget', 'group', 'notification'].map((s) => `/api/${s}/ping`);
  const deadline = Date.now() + 5 * 60_000;
  for (;;) {
    const results = await Promise.all(pings.map((p) => fetch(API_URL + p).then((r) => r.ok, () => false)));
    if (results.every(Boolean)) return;
    if (Date.now() > deadline) throw new Error(`Servisler 5 dakikada hazır olmadı (${API_URL})`);
    console.log('  … servisler bekleniyor');
    await sleep(5000);
  }
}

// ---------------------------------------------------------------- Tarih

// "Bugün" sunucularla aynı takvime göre (Europe/Istanbul)
const TODAY = new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Istanbul' }).format(new Date());
const [TY, TM, TD] = TODAY.split('-').map(Number);

const pad = (n) => String(n).padStart(2, '0');
const daysIn = (y, m) => new Date(Date.UTC(y, m, 0)).getUTCDate();

/** Bu aydan `back` ay önceki ayın {y, m} değeri. */
function monthBack(back) {
  const idx = TY * 12 + (TM - 1) - back;
  return { y: Math.floor(idx / 12), m: (idx % 12) + 1 };
}

/** Ayın gününü tarihe çevirir; ay kısaysa son güne, bu aysa bugüne kırpar. Geleceği null döner. */
function dateIn({ y, m }, day) {
  const d = Math.min(day, daysIn(y, m));
  const iso = `${y}-${pad(m)}-${pad(d)}`;
  return iso <= TODAY ? iso : null;
}

/** Bugünden `n` gün sonrası (eksi değer geçmiş). */
function addDays(n) {
  const t = new Date(Date.UTC(TY, TM - 1, TD + n));
  return t.toISOString().slice(0, 10);
}

const PERIOD = `${TY}-${pad(TM)}`;

// Tekrarlanabilir "rastgele" tutarlar: her çalıştırmada aynı veri
let seed = 20261214;
function rnd() {
  seed = (seed * 1103515245 + 12345) % 2147483648;
  return seed / 2147483648;
}
const amount = (min, max) => Math.round((min + rnd() * (max - min)) * 100) / 100;

// ---------------------------------------------------------------- Adımlar

async function loginOrRegister(key) {
  const u = USERS[key];
  try {
    const res = await api('POST', '/api/auth/login', { body: { email: u.email, password: PASSWORD } });
    console.log(`✓ ${u.email} zaten var, giriş yapıldı`);
    return { ...u, id: res.user.id, token: res.accessToken };
  } catch (e) {
    if (e.status !== 401) throw e;
  }
  await api('POST', '/api/auth/register', { body: { ...u, password: PASSWORD } });
  const res = await api('POST', '/api/auth/login', { body: { email: u.email, password: PASSWORD } });
  console.log(`+ ${u.email} oluşturuldu`);
  return { ...u, id: res.user.id, token: res.accessToken };
}

async function categoryMap(token) {
  const list = await api('GET', '/api/categories', { token });
  const map = {};
  for (const c of list) if (c.active) map[`${c.type}:${c.name}`] = c.id;
  return (type, name) => {
    const id = map[`${type}:${name}`];
    if (!id) throw new Error(`Kategori bulunamadı: ${type} ${name}`);
    return id;
  };
}

/**
 * Kişisel veri: son 4 ayın gelir/giderleri, bu ayın bütçeleri, abonelikler ve faturalar.
 * Bütçeler işlemlerden önce açılır ki eşik aşımı bildirimleri de oluşsun.
 */
async function seedPersonal(user, profile) {
  const { token } = user;
  const existing = await api('GET', '/api/transactions?size=1', { token });
  if (existing.page.totalElements > 0) {
    console.log(`  ${user.email}: kişisel veri zaten var, atlandı`);
    return;
  }
  const cat = await categoryMap(token);

  for (const b of profile.budgets) {
    await api('POST', '/api/budgets', {
      token,
      body: { categoryId: cat('EXPENSE', b.category), period: PERIOD, limitAmount: b.limit, alertThreshold: 80 },
    });
  }

  let count = 0;
  const tx = async (type, category, amt, date, description, paymentMethod = 'CARD') => {
    if (!date) return;
    await api('POST', '/api/transactions', {
      token,
      body: { type, categoryId: cat(type, category), amount: amt, transactionDate: date, description, paymentMethod },
    });
    count++;
  };

  for (let back = 3; back >= 0; back--) {
    const month = monthBack(back);
    await tx('INCOME', 'Maaş', profile.salary, dateIn(month, 1), 'Aylık maaş', 'TRANSFER');
    for (const day of [4, 11, 18, 25]) {
      await tx('EXPENSE', 'Market', amount(...profile.market), dateIn(month, day), 'Haftalık market alışverişi');
    }
    await tx('EXPENSE', 'Ulaşım', amount(400, 900), dateIn(month, 6), 'İstanbulkart dolum');
    await tx('EXPENSE', 'Ulaşım', amount(150, 450), dateIn(month, 20), 'Taksi');
    await tx('EXPENSE', 'Eğlence', amount(350, 800), dateIn(month, 9), 'Sinema ve yemek');
    await tx('EXPENSE', 'Eğlence', amount(300, 700), dateIn(month, 13), 'Konser bileti');
    await tx('EXPENSE', 'Fatura', amount(550, 950), dateIn(month, 12), 'Elektrik faturası');
    if (back % 2 === 1) await tx('EXPENSE', 'Sağlık', amount(250, 900), dateIn(month, 16), 'Eczane', 'CASH');
    if (back === 1) await tx('INCOME', 'Ek Gelir', profile.extra, dateIn(month, 22), 'Serbest çalışma ödemesi', 'TRANSFER');
  }

  for (const s of profile.subscriptions) {
    await api('POST', '/api/subscriptions', {
      token,
      body: {
        name: s.name, categoryId: cat('EXPENSE', 'Abonelik'), amount: s.amount, billingCycle: s.cycle,
        startDate: s.start, endDate: null, reminderDaysBefore: 3, autoCreateExpense: true,
      },
    });
  }

  for (const b of profile.bills) {
    const bill = await api('POST', '/api/bills', {
      token,
      body: { name: b.name, categoryId: cat('EXPENSE', 'Fatura'), amount: b.amount, dueDate: b.due, recurrence: 'MONTHLY' },
    });
    if (b.paid) {
      await api('POST', `/api/bills/${bill.id}/pay`, {
        token, body: { paidAmount: b.amount, paidDate: b.paidDate ?? b.due, paymentMethod: 'CARD' },
      });
    }
  }

  console.log(`  ${user.email}: ${count} işlem, ${profile.budgets.length} bütçe, `
    + `${profile.subscriptions.length} abonelik, ${profile.bills.length} fatura`);
}

async function seedGroups(ayse, mehmet, zeynep) {
  const groups = await api('GET', '/api/groups', { token: ayse.token });
  if (groups.some((g) => g.name === GROUP_NAME)) {
    console.log('  Grup verisi zaten var, atlandı');
    return;
  }

  // Ev Arkadaşları: Zeynep davetle, Mehmet davet koduyla katılır
  const home = await api('POST', '/api/groups', {
    token: ayse.token, body: { name: GROUP_NAME, description: 'Kadıköy\'deki evin ortak giderleri' },
  });
  await api('POST', `/api/groups/${home.id}/invitations`, { token: ayse.token, body: { email: zeynep.email } });
  const invitations = await api('GET', '/api/invitations/me', { token: zeynep.token });
  const invite = invitations.find((i) => i.groupId === home.id) ?? invitations[0];
  await api('POST', `/api/invitations/${invite.id}/accept`, { token: zeynep.token });
  await api('POST', '/api/groups/join', { token: mehmet.token, body: { inviteCode: home.inviteCode } });

  const all = [ayse.id, mehmet.id, zeynep.id];
  const expense = (who, body) => api('POST', `/api/groups/${home.id}/expenses`, {
    token: who.token, body: { participantIds: all, splitType: 'EQUAL', ...body },
  });
  const thisMonth = monthBack(0);
  const lastMonth = monthBack(1);

  await expense(ayse, { description: 'Kira', amount: 27000, paidByUserId: ayse.id, category: 'RENT', expenseDate: dateIn(lastMonth, 3) });
  await expense(ayse, { description: 'Kira', amount: 27000, paidByUserId: ayse.id, category: 'RENT', expenseDate: dateIn(thisMonth, 3) });
  await expense(mehmet, { description: 'Market (ortak)', amount: 2340.6, paidByUserId: mehmet.id, category: 'FOOD', expenseDate: dateIn(thisMonth, 5) });
  await expense(zeynep, {
    description: 'İnternet + doğalgaz', amount: 1850, paidByUserId: zeynep.id, category: 'BILLS',
    expenseDate: dateIn(thisMonth, 8), splitType: 'PERCENTAGE', participantIds: null,
    shares: [{ userId: ayse.id, percent: 40 }, { userId: mehmet.id, percent: 30 }, { userId: zeynep.id, percent: 30 }],
  });
  await expense(mehmet, { description: 'Temizlik malzemesi', amount: 685.4, paidByUserId: mehmet.id, category: 'SHOPPING', expenseDate: dateIn(thisMonth, 10) });

  // Zeynep geçen ayın kira payını ödedi (onaylandı); Mehmet'in ödemesi onay bekliyor
  const paid = await api('POST', `/api/groups/${home.id}/settlements`, {
    token: zeynep.token, body: { toUserId: ayse.id, amount: 9000, note: 'Geçen ayın kira payı' },
  });
  await api('POST', `/api/groups/${home.id}/settlements/${paid.id}/confirm`, { token: ayse.token });
  await api('POST', `/api/groups/${home.id}/settlements`, {
    token: mehmet.token, body: { toUserId: ayse.id, amount: 5000, note: 'Kira payının bir kısmı' },
  });

  // Kaş Tatili: Ayşe ve Mehmet, tutarı kalem kalem bölüştürülmüş harcama
  const trip = await api('POST', '/api/groups', {
    token: mehmet.token, body: { name: TRIP_NAME, description: 'Yaz tatili ortak masrafları' },
  });
  await api('POST', '/api/groups/join', { token: ayse.token, body: { inviteCode: trip.inviteCode } });
  const tripDate = dateIn(monthBack(2), 15);
  await api('POST', `/api/groups/${trip.id}/expenses`, {
    token: mehmet.token,
    body: {
      description: 'Pansiyon (3 gece)', amount: 9600, paidByUserId: mehmet.id, category: 'TRAVEL',
      expenseDate: tripDate, splitType: 'EQUAL', participantIds: [ayse.id, mehmet.id],
    },
  });
  await api('POST', `/api/groups/${trip.id}/expenses`, {
    token: ayse.token,
    body: {
      description: 'Tekne turu ve akşam yemeği', amount: 3200, paidByUserId: ayse.id, category: 'TRAVEL',
      expenseDate: tripDate, splitType: 'EXACT',
      shares: [{ userId: ayse.id, amount: 1400 }, { userId: mehmet.id, amount: 1800 }],
    },
  });

  console.log(`  Gruplar: "${GROUP_NAME}" (3 üye, 5 harcama, 2 ödeme), "${TRIP_NAME}" (2 üye, 2 harcama)`);
}

// ---------------------------------------------------------------- Ana akış

const PROFILES = {
  ayse: {
    salary: 62000, extra: 8500, market: [900, 1700],
    budgets: [
      { category: 'Market', limit: 2600 },     // ~%90: uyarı
      { category: 'Eğlence', limit: 800 },     // aşıldı
      { category: 'Ulaşım', limit: 2500 },
      { category: 'Fatura', limit: 2000 },
    ],
    subscriptions: [
      { name: 'Netflix', amount: 229.99, cycle: 'MONTHLY', start: addDays(-120) },
      { name: 'Spotify', amount: 99.99, cycle: 'MONTHLY', start: addDays(-200) },
      { name: 'Spor salonu', amount: 1450, cycle: 'MONTHLY', start: addDays(-45) },
      { name: 'iCloud 200 GB', amount: 1199, cycle: 'YEARLY', start: addDays(-330) },
    ],
    bills: [
      { name: 'Elektrik', amount: 742.5, due: addDays(-6), paid: true },
      { name: 'İnternet', amount: 549, due: addDays(4), paid: false },
      { name: 'Doğalgaz', amount: 1180, due: addDays(-2), paid: false },
    ],
  },
  mehmet: {
    salary: 48000, extra: 4000, market: [700, 1300],
    budgets: [{ category: 'Market', limit: 4000 }, { category: 'Eğlence', limit: 1500 }],
    subscriptions: [{ name: 'YouTube Premium', amount: 79.99, cycle: 'MONTHLY', start: addDays(-90) }],
    bills: [{ name: 'Telefon', amount: 450, due: addDays(7), paid: false }],
  },
  zeynep: {
    salary: 55000, extra: 6000, market: [800, 1500],
    budgets: [{ category: 'Market', limit: 4500 }],
    subscriptions: [{ name: 'Disney+', amount: 164.9, cycle: 'MONTHLY', start: addDays(-60) }],
    bills: [{ name: 'Telefon', amount: 390, due: addDays(-10), paid: true }],
  },
};

async function main() {
  console.log(`Demo verisi → ${API_URL} (bugün ${TODAY})`);
  await waitForServices();

  const ayse = await loginOrRegister('ayse');
  const mehmet = await loginOrRegister('mehmet');
  const zeynep = await loginOrRegister('zeynep');

  for (const [key, user] of [['ayse', ayse], ['mehmet', mehmet], ['zeynep', zeynep]]) {
    await seedPersonal(user, PROFILES[key]);
  }
  await seedGroups(ayse, mehmet, zeynep);

  console.log(`Tamam. Giriş: ${Object.values(USERS).map((u) => u.email).join(', ')} (şifre: DEMO_PASSWORD)`);
}

main().catch((e) => {
  console.error('✗ Demo verisi yüklenemedi:', e.message);
  process.exit(1);
});
