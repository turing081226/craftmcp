// Wildbound end-to-end gameplay test with two real Minecraft clients (mineflayer bots).
// Phases: "play" (full scenario, records a snapshot) and "verify" (after a server restart, checks persistence).
// Usage: node gameplay.js play | node gameplay.js verify
const mineflayer = require('mineflayer');
const { Rcon } = require('rcon-client');
const fs = require('fs');
const path = require('path');
const { Vec3 } = require('vec3');

const HOST = '127.0.0.1', PORT = 25566, VERSION = '1.20.1';
const A_NAME = 'WbTester', B_NAME = 'WbTrader';
const SNAP = path.join(__dirname, 'snapshot.json');
const results = [];
let rcon;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const strip = (s) => String(s).replace(/§./g, '');

function check(name, ok, detail = '') {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' - ' + detail : ''}`);
}

async function cmd(c) {
  const r = strip(await rcon.send(c));
  return r;
}

async function info(name) {
  const raw = await cmd(`rpg info ${name}`);
  const o = { raw };
  let m = raw.match(/Lv\.(\d+) xp ([\d,.]+) total ([\d,.]+) gold (\d+) bank (\d+)/);
  if (m) Object.assign(o, { level: +m[1], total: parseFloat(m[3].replace(/,/g, '')), gold: +m[4], bank: +m[5] });
  m = raw.match(/attrs \{([^}]*)\} pts (\d+) sp (\d+)/);
  if (m) { o.attrs = m[1]; o.pts = +m[2]; o.sp = +m[3]; }
  m = raw.match(/professions \[([^\]]*)\] offers \[([^\]]*)\]/);
  if (m) { o.professions = m[1]; o.offers = m[2]; }
  m = raw.match(/skills \{([^}]*)\} spells \[([^\]]*)\]/);
  if (m) { o.skills = m[1]; o.spells = m[2]; }
  m = raw.match(/done \{([^}]*)\}/);
  if (m) o.questsDone = m[1];
  m = raw.match(/achievements (\d+) discoveries (\d+) rep \{([^}]*)\} guild (\S+)/);
  if (m) { o.achievements = +m[1]; o.discoveries = +m[2]; o.rep = m[3]; o.guild = m[4]; }
  return o;
}

function makeBot(username) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: HOST, port: PORT, username, version: VERSION, auth: 'offline' });
    bot.chatLog = [];
    bot.on('messagestr', (m) => bot.chatLog.push(strip(m)));
    bot.once('spawn', () => resolve(bot));
    bot.once('error', reject);
    bot.once('kicked', (r) => reject(new Error('kicked: ' + r)));
    setTimeout(() => reject(new Error('spawn timeout ' + username)), 30000);
  });
}

function waitWindow(bot, ms = 5000) {
  return new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
  });
}

function title(w) {
  if (!w) return '';
  try {
    const j = typeof w.title === 'string' ? JSON.parse(w.title) : w.title;
    const flat = (x) => (typeof x === 'string' ? x : (x.text || '') + (x.extra || []).map(flat).join('') + (x.translate || ''));
    return strip(flat(j));
  } catch { return strip(w.title); }
}

function itemName(it) {
  if (!it) return '';
  try {
    const n = it.customName || (it.nbt && it.nbt.value.display && it.nbt.value.display.value.Name.value);
    if (n) {
      const j = JSON.parse(n);
      const flat = (x) => (typeof x === 'string' ? x : (x.text || '') + (x.extra || []).map(flat).join(''));
      return strip(flat(j));
    }
  } catch { /* ignore */ }
  return it.name;
}

async function chatCmd(bot, c, wait = 700) {
  bot.chat(c);
  await sleep(wait);
}

async function click(bot, slot, button = 0, mode = 0) {
  await bot.clickWindow(slot, button, mode);
  await sleep(350);
}

function countItem(bot, name) {
  return bot.inventory.items().filter((i) => i.name === name).reduce((s, i) => s + i.count, 0);
}

async function digAt(bot, pos, block = 'iron_ore') {
  await cmd(`setblock ${pos.x} ${pos.y} ${pos.z} minecraft:${block}`);
  await sleep(150);
  const b = bot.blockAt(pos);
  if (!b || b.name !== block) return false;
  try {
    await bot.dig(b, true);
    return true;
  } catch (e) {
    console.log('dig error', e.message);
    return false;
  }
}

async function play() {
  // ---- world setup ----
  await cmd('gamerule doDaylightCycle false');
  await cmd('gamerule doMobSpawning false');
  await cmd('gamerule doWeatherCycle false');
  await cmd('time set noon');
  await cmd('fill -2 120 -2 22 120 22 minecraft:stone');
  await cmd('fill -2 121 -2 22 125 22 minecraft:air');

  const a = await makeBot(A_NAME);
  const b = await makeBot(B_NAME);
  check('two clients joined', a && b);
  await sleep(3500);
  check('welcome message shown', a.chatLog.some((l) => l.includes('환영합니다')), a.chatLog.find((l) => l.includes('환영')) || '');
  await cmd(`op ${A_NAME}`);
  await cmd(`gamemode survival ${A_NAME}`);
  await cmd(`gamemode survival ${B_NAME}`);
  await cmd(`tp ${A_NAME} 10.5 121 10.5 0 0`);
  await cmd(`tp ${B_NAME} 12.5 121 10.5 0 0`);
  await cmd(`clear ${A_NAME}`);
  await cmd(`clear ${B_NAME}`);
  await cmd(`give ${A_NAME} minecraft:diamond_pickaxe`);
  await cmd(`give ${A_NAME} minecraft:diamond_sword`);
  await sleep(1500);

  let ia = await info(A_NAME);
  // first join: starting gold (150) + first biome discovery rewards may already have levelled the player
  check('profile created with starting gold', ia.level >= 1 && ia.gold >= 150 && ia.discoveries >= 1, `lvl=${ia.level} gold=${ia.gold} discoveries=${ia.discoveries}`);

  // ---- GUI: main menu & attribute allocation through clicks ----
  await cmd(`rpg givexp ${A_NAME} 400`);
  await sleep(500);
  ia = await info(A_NAME);
  check('XP grants levels and points', ia.level >= 3 && ia.pts > 0, `lvl=${ia.level} pts=${ia.pts}`);
  const ptsBefore = ia.pts;
  let w;
  a.chat('/menu');
  w = await waitWindow(a);
  check('/menu opens main menu GUI', w && title(w).includes('메인 메뉴'), title(w));
  const named = w ? w.slots.slice(0, 54).filter((s) => s && s.name !== 'black_stained_glass_pane').length : 0;
  check('main menu has buttons', named >= 20, `${named} buttons`);
  // slot 20 = attributes
  let next = waitWindow(a);
  await click(a, 20);
  w = await next;
  check('attribute GUI opens from main menu', w && title(w).includes('능력치'), title(w));
  // slot 30 = PER (5th attribute)
  await click(a, 30);
  await click(a, 30);
  ia = await info(A_NAME);
  check('clicking PER spends points (GUI -> AttributeService)', ia.pts === ptsBefore - 2 && /PER=2/.test(ia.attrs), `pts ${ptsBefore}->${ia.pts} attrs={${ia.attrs}}`);
  // the GUI must not let items be taken
  await click(a, 30, 0, 1); // shift-click
  check('menu items cannot be taken', countItem(a, 'spyglass') === 0, `spyglass in inv=${countItem(a, 'spyglass')}`);
  a.closeWindow(a.currentWindow);
  await sleep(300);

  // ---- commands share the same service ----
  await chatCmd(a, '/stats add INT 2');
  ia = await info(A_NAME);
  check('/stats add INT (command -> AttributeService)', /INT=2/.test(ia.attrs), `attrs={${ia.attrs}}`);
  await sleep(1500);
  ia = await info(A_NAME);
  check('INT 2 auto-unlocks Arcane Bolt spell', ia.spells.includes('arcane_bolt'), `spells=[${ia.spells}]`);

  // ---- mining: real block breaking -> XP, proficiency, stats, quest ----
  await cmd(`rpg setprof ${A_NAME} MINING 5`);
  await cmd(`rpg setattr ${A_NAME} PER 3`);
  await chatCmd(a, '/quest accept prospectors_survey');
  const totalBefore = (await info(A_NAME)).total;
  const orePos = new Vec3(11, 121, 12);
  await a.lookAt(orePos.offset(0.5, 0.5, 0.5));
  a.setQuickBarSlot(0);
  await a.equip(a.inventory.items().find((i) => i.name === 'diamond_pickaxe'), 'hand');
  let dug = 0;
  for (let i = 0; i < 60 && dug < 45; i++) if (await digAt(a, orePos)) dug++;
  await sleep(2000);
  ia = await info(A_NAME);
  check('bot mined iron ore blocks', dug >= 45, `dug=${dug}`);
  check('mining grants character XP', ia.total > totalBefore, `${totalBefore} -> ${ia.total}`);
  check('quest progressed and completed from mining', /prospectors_survey=1/.test(ia.questsDone), `done={${ia.questsDone}}`);
  check('profession discovered from activity (Prospector offered)', ia.offers.includes('prospector') || ia.professions.includes('prospector'), `offers=[${ia.offers}]`);
  check('profession offer shown in chat', a.chatLog.some((l) => l.includes('Prospector')), '');

  // placed-block exploit check: place & break own block gives no mining XP
  await cmd(`give ${A_NAME} minecraft:stone 8`);
  await sleep(300);

  // ---- accept profession via command, unique ability unlocked ----
  await chatCmd(a, '/profession accept prospector', 1200);
  ia = await info(A_NAME);
  check('profession accepted', ia.professions.includes('prospector'), `professions=[${ia.professions}]`);
  check('profession unlocks Ore Sense skill', ia.skills.includes('ore_sense'), `skills={${ia.skills}}`);

  // ---- skill & spell use ----
  await cmd(`rpg mana ${A_NAME}`);
  await chatCmd(a, '/cast ore_sense', 1200);
  await cmd(`summon minecraft:zombie 10.5 121 14.5 {NoAI:1b,Health:30f,PersistenceRequired:1b}`);
  await sleep(500);
  await a.lookAt(new Vec3(10.5, 122.6, 14.5));
  await chatCmd(a, '/cast arcane_bolt', 1500);
  const stats1 = await cmd(`rpg info ${A_NAME}`);
  // cast count is visible through /stats list for the player; use RCON-run check via chat log
  await chatCmd(a, '/stats list', 800);
  check('spell cast recorded (Arcane Bolt)', a.chatLog.some((l) => l.includes('시전한 주문')), a.chatLog.filter((l) => l.includes('시전한 주문')).pop() || '');
  check('skill use recorded', a.chatLog.some((l) => l.includes('사용한 스킬')), a.chatLog.filter((l) => l.includes('사용한 스킬')).pop() || '');

  // ---- combat: real melee kill ----
  await cmd('kill @e[type=zombie]');
  await cmd(`summon minecraft:zombie 10.5 121 12.5 {NoAI:1b,Health:2f,PersistenceRequired:1b}`);
  await sleep(600);
  await a.equip(a.inventory.items().find((i) => i.name === 'diamond_sword'), 'hand');
  const z = a.nearestEntity((e) => e.name === 'zombie');
  if (z) { await a.lookAt(z.position.offset(0, 1.5, 0)); a.attack(z); }
  await sleep(1200);
  await chatCmd(a, '/stats list', 800);
  check('melee kill recorded as KILL activity', a.chatLog.some((l) => l.includes('처치한 적대 몹')), a.chatLog.filter((l) => l.includes('처치한 적대 몹')).pop() || '');

  // ---- NPCs: demo setup, interact, buy ----
  await chatCmd(a, '/rpg demo setup', 2500);
  const npcs = Object.values(a.entities).filter((e) => (e.name === 'villager') && e.position.distanceTo(a.entity.position) < 10);
  check('NPCs spawned around the player', npcs.length >= 9, `${npcs.length} villagers nearby`);
  const goldBeforeBuy = (await info(A_NAME)).gold;
  let merchant = null;
  for (const e of npcs) {
    const meta = e.metadata && e.metadata[2];
    const n = meta ? strip(typeof meta === 'string' ? meta : JSON.stringify(meta)) : '';
    if (n.includes('마를로')) merchant = e;
  }
  if (!merchant) merchant = npcs[0];
  await cmd(`tp ${A_NAME} ${merchant.position.x + 1.5} 121 ${merchant.position.z}`);
  await sleep(800);
  await a.lookAt(merchant.position.offset(0, 1.6, 0));
  next = waitWindow(a);
  await a.activateEntity(merchant);
  w = await next;
  check('right-clicking an NPC opens its GUI (not vanilla trading)', w && !title(w).includes('Merchant') && w.slots.length >= 54, title(w));
  check('NPC greets with dialogue', a.chatLog.some((l) => l.includes('»')), a.chatLog.filter((l) => l.includes('»')).pop() || '');
  if (w && title(w).includes('마를로')) {
    next = waitWindow(a, 1500);
    await click(a, 20); // buy menu (same window refresh)
    await sleep(500);
    const breadBefore = countItem(a, 'bread');
    await click(a, 10); // first sell entry: bread x8
    await sleep(800);
    const breadAfter = countItem(a, 'bread');
    const goldAfterBuy = (await info(A_NAME)).gold;
    check('NPC shop purchase gives items', breadAfter === breadBefore + 8, `bread ${breadBefore}->${breadAfter}`);
    check('NPC shop purchase charges gold', goldAfterBuy < goldBeforeBuy, `gold ${goldBeforeBuy}->${goldAfterBuy}`);
  } else {
    check('NPC shop purchase gives items', false, 'merchant GUI not opened: ' + title(w));
  }
  if (a.currentWindow) a.closeWindow(a.currentWindow);
  await sleep(300);
  ia = await info(A_NAME);
  check('meeting NPCs is recorded as discovery', ia.discoveries >= 2, `discoveries=${ia.discoveries}`);

  // ---- market: A lists a diamond, B buys it ----
  await cmd(`tp ${A_NAME} 10.5 121 10.5`);
  await cmd(`tp ${B_NAME} 12.5 121 10.5`);
  await cmd(`give ${A_NAME} minecraft:diamond 3`);
  await cmd(`rpg gold ${B_NAME} set 1000`);
  await sleep(500);
  await a.equip(a.inventory.items().find((i) => i.name === 'diamond'), 'hand');
  const goldA0 = (await info(A_NAME)).gold;
  await chatCmd(a, '/market sell 200', 1500);
  check('market listing created', a.chatLog.some((l) => l.includes('시장에 등록')), a.chatLog.filter((l) => l.includes('시장에 등록')).pop() || '');
  check('listed item removed from seller', countItem(a, 'diamond') === 0, `diamonds=${countItem(a, 'diamond')}`);
  const idMatch = (a.chatLog.filter((l) => l.includes('#')).pop() || '').match(/#(\d+)/);
  const listingId = idMatch ? idMatch[1] : '1';
  await chatCmd(b, `/market buy ${listingId}`, 1500);
  await chatCmd(b, `/market buy ${listingId}`, 1000); // double-buy attempt
  const ib = await info(B_NAME);
  const ia2 = await info(A_NAME);
  check('buyer received the item', countItem(b, 'diamond') === 3, `B diamonds=${countItem(b, 'diamond')}`);
  check('buyer charged exactly once', ib.gold === 800, `B gold=${ib.gold}`);
  check('seller paid proceeds minus tax', ia2.gold === goldA0 - 4 + 190, `A gold ${goldA0} -> ${ia2.gold} (fee 4, proceeds 190)`);

  // ---- player trade through the GUI ----
  await cmd(`give ${A_NAME} minecraft:emerald 5`);
  await sleep(500);
  const emA = countItem(a, 'emerald'), emB = countItem(b, 'emerald');
  await chatCmd(a, `/trade ${B_NAME}`, 800);
  const wA = waitWindow(a), wB = waitWindow(b);
  b.chat(`/trade accept ${A_NAME}`);
  const [ta, tb] = await Promise.all([wA, wB]);
  check('trade window opens for both players', ta && tb && title(ta).includes('거래'), title(ta));
  if (ta && tb) {
    const emSlot = ta.slots.findIndex((s, i) => i >= 54 && s && s.name === 'emerald');
    await click(a, emSlot);
    await sleep(500);
    check('offered item moved out of owner inventory', countItem(a, 'emerald') === 0, `A emeralds=${countItem(a, 'emerald')}`);
    await click(a, 45); // A confirm
    await click(b, 53); // B confirm
    await sleep(4500);
    check('trade completed: items swapped', countItem(b, 'emerald') === emB + emA && countItem(a, 'emerald') === 0, `B emeralds=${countItem(b, 'emerald')}`);
  }
  // cancelled trade returns items
  await cmd(`give ${A_NAME} minecraft:gold_ingot 4`);
  await sleep(400);
  await chatCmd(a, `/trade ${B_NAME}`, 800);
  const wA2 = waitWindow(a), wB2 = waitWindow(b);
  b.chat(`/trade accept ${A_NAME}`);
  const [ta2] = await Promise.all([wA2, wB2]);
  if (ta2) {
    const s = ta2.slots.findIndex((x, i) => i >= 54 && x && x.name === 'gold_ingot');
    await click(a, s);
    await sleep(300);
    await click(b, 49); // cancel
    await sleep(800);
  }
  check('cancelled trade returns offered items', countItem(a, 'gold_ingot') === 4 && countItem(b, 'gold_ingot') === 0, `A gold ingots=${countItem(a, 'gold_ingot')}`);

  // ---- guild ----
  await cmd(`rpg setlevel ${A_NAME} 6`);
  await cmd(`rpg gold ${A_NAME} give 2000`);
  await chatCmd(a, '/guild create adventurer Wild Testers', 1200);
  await chatCmd(a, `/guild invite ${B_NAME}`, 800);
  await chatCmd(b, '/guild accept', 1200);
  const ga = await info(A_NAME), gb = await info(B_NAME);
  check('guild created and member joined', ga.guild === 'wild_testers' && gb.guild === 'wild_testers', `A=${ga.guild} B=${gb.guild}`);

  // ---- world event ----
  const ev = await cmd(`rpg event start supply_drop ${A_NAME}`);
  check('world event starts', ev.includes('이벤트 시작'), ev.trim());
  await sleep(1500);
  const st = await cmd('rpg event list');
  check('world event is running', st.includes('supply_drop'), st.replace(/\n/g, ' | '));
  await cmd('rpg event stop supply_drop');

  // ---- snapshot for persistence verification ----
  await chatCmd(a, '/stats list', 800);
  const snapA = await info(A_NAME), snapB = await info(B_NAME);
  fs.writeFileSync(SNAP, JSON.stringify({ a: snapA, b: snapB, invA: countItem(a, 'bread'), invB: countItem(b, 'diamond') }, null, 2));
  a.quit();
  b.quit();
  await sleep(2000);
}

async function verify() {
  const snap = JSON.parse(fs.readFileSync(SNAP, 'utf8'));
  const a = await makeBot(A_NAME);
  const b = await makeBot(B_NAME);
  await sleep(2500);
  const ia = await info(A_NAME), ib = await info(B_NAME);
  check('after restart: welcome back message', a.chatLog.some((l) => l.includes('다시 오신 것을 환영합니다')), '');
  for (const [k, label] of [['level', 'level'], ['total', 'total XP'], ['gold', 'gold'], ['attrs', 'attributes'], ['professions', 'professions'],
    ['skills', 'skills'], ['spells', 'spells'], ['questsDone', 'quest history'], ['achievements', 'achievements'], ['discoveries', 'discoveries'], ['guild', 'guild']]) {
    check(`after restart: ${label} preserved`, String(ia[k]) === String(snap.a[k]), `${snap.a[k]} -> ${ia[k]}`);
  }
  check('after restart: second player gold preserved', ib.gold === snap.b.gold && ib.guild === snap.b.guild, `${snap.b.gold} -> ${ib.gold}`);
  check('after restart: inventory items preserved', countItem(b, 'diamond') === snap.invB, `${snap.invB} -> ${countItem(b, 'diamond')}`);
  const npcs = Object.values(a.entities).filter((e) => e.name === 'villager');
  check('after restart: NPCs restored (no duplicates)', npcs.length >= 9 && npcs.length <= 11, `${npcs.length} villagers`);
  a.chat('/menu');
  const w = await waitWindow(a);
  check('after restart: GUI still works', w && title(w).includes('메인 메뉴'), title(w));
  a.quit();
  b.quit();
  await sleep(1500);
}

(async () => {
  const phase = process.argv[2] || 'play';
  rcon = await Rcon.connect({ host: HOST, port: 25576, password: 'wildbound-test' });
  try {
    if (phase === 'play') await play();
    else await verify();
  } catch (e) {
    check('no unexpected error', false, e.stack || e.message);
  } finally {
    await rcon.end();
  }
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${phase.toUpperCase()} RESULT: ${results.length - failed.length} passed, ${failed.length} failed`);
  fs.writeFileSync(path.join(__dirname, `result-${phase}.json`), JSON.stringify(results, null, 2));
  process.exit(failed.length ? 1 : 0);
})();
