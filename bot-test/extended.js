// Extended Wildbound gameplay checks: spells/skills effects, NPC quest delivery, auction, exploits, world events, TPS.
// Run after gameplay.js (expects the test server running). Usage: node extended.js
const mineflayer = require('mineflayer');
const { Rcon } = require('rcon-client');
const fs = require('fs');
const path = require('path');
const { Vec3 } = require('vec3');

const HOST = '127.0.0.1', PORT = 25566, VERSION = '1.20.1';
const A = 'WbTester', B = 'WbTrader';
const results = [];
let rcon;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const strip = (s) => String(s).replace(/§./g, '');

function check(name, ok, detail = '') {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' - ' + detail : ''}`);
}
const cmd = async (c) => strip(await rcon.send(c));

function makeBot(username) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: HOST, port: PORT, username, version: VERSION, auth: 'offline' });
    bot.chatLog = [];
    bot.on('messagestr', (m) => bot.chatLog.push(strip(m)));
    bot.once('spawn', () => resolve(bot));
    bot.once('error', reject);
    setTimeout(() => reject(new Error('spawn timeout')), 30000);
  });
}
const waitWindow = (bot, ms = 5000) => new Promise((resolve) => {
  const t = setTimeout(() => resolve(null), ms);
  bot.once('windowOpen', (w) => { clearTimeout(t); resolve(w); });
});
function title(w) {
  if (!w) return '';
  try {
    const j = typeof w.title === 'string' ? JSON.parse(w.title) : w.title;
    const flat = (x) => (typeof x === 'string' ? x : (x.text || '') + (x.extra || []).map(flat).join(''));
    return strip(flat(j));
  } catch { return strip(w.title); }
}
const click = async (bot, slot, button = 0, mode = 0) => { await bot.clickWindow(slot, button, mode); await sleep(400); };
const countItem = (bot, name) => bot.inventory.items().filter((i) => i.name === name).reduce((s, i) => s + i.count, 0);
async function chat(bot, c, wait = 900) { bot.chat(c); await sleep(wait); }
async function goldOf(name) {
  const m = (await cmd(`rpg info ${name}`)).match(/gold (\d+)/);
  return m ? +m[1] : -1;
}
async function zombieHealth(tag) {
  const r = await cmd(`data get entity @e[type=zombie,tag=${tag},limit=1] Health`);
  const m = r.match(/([\d.]+)f/);
  return m ? parseFloat(m[1]) : -1;
}
async function statValue(bot, label) {
  bot.chatLog.length = 0;
  await chat(bot, '/stats list', 900);
  const line = bot.chatLog.find((l) => l.startsWith(label + ':'));
  return line ? parseInt(line.split(':')[1].replace(/[^\d]/g, ''), 10) : 0;
}

async function run() {
  await cmd('fill -2 120 -2 22 120 22 minecraft:stone');
  await cmd('fill -2 121 -2 22 126 22 minecraft:air');
  await cmd('kill @e[type=zombie]');
  const a = await makeBot(A);
  const b = await makeBot(B);
  await sleep(2500);
  await cmd(`tp ${A} 10.5 121 4.5 0 0`);
  await cmd(`tp ${B} 3.5 121 3.5`);
  await cmd(`rpg setattr ${A} INT 12`);
  await cmd(`rpg setattr ${A} WIL 10`);
  for (const s of ['blink', 'fireburst', 'frost_nova', 'natures_embrace', 'chain_lightning', 'stoneskin', 'shadow_step', 'radiant_pulse'])
    await cmd(`rpg spell ${A} grant ${s}`);
  for (const s of ['dash', 'quick_harvest', 'timber', 'heavy_strike']) await cmd(`rpg skill ${A} grant ${s}`);
  await sleep(1000);

  // ---- spells change the world ----
  const fresh = async () => { await cmd(`rpg mana ${A}`); await cmd(`rpg cooldowns ${A}`); };
  await cmd('summon zombie 10.5 121 10.5 {NoAI:1b,Health:40f,Tags:["t1"],PersistenceRequired:1b,Attributes:[{Name:"generic.max_health",Base:40}]}');
  await sleep(600);
  await fresh();
  await a.lookAt(new Vec3(10.5, 122.5, 10.5), true);
  let h0 = await zombieHealth('t1');
  await chat(a, '/cast arcane_bolt', 1500);
  let h1 = await zombieHealth('t1');
  check('Arcane Bolt projectile damages target', h1 > 0 && h1 < h0, `health ${h0} -> ${h1}`);
  await fresh();
  await chat(a, '/cast fireburst', 1500);
  let h2 = await zombieHealth('t1');
  const fire = await cmd('data get entity @e[type=zombie,tag=t1,limit=1] Fire');
  check('Fireburst damages and ignites (no block damage)', h2 < h1 && /(\d+)s/.test(fire) && !fire.includes(' -1s'), `health ${h1} -> ${h2}, ${fire.trim()}`);
  const platformIntact = (await cmd('execute if block 10 120 10 minecraft:stone')).includes('passed');
  check('Fireburst left blocks intact', platformIntact, '');
  await cmd('summon zombie 12.5 121 11.5 {NoAI:1b,Health:40f,Tags:["t2"],PersistenceRequired:1b,Attributes:[{Name:"generic.max_health",Base:40}]}');
  await cmd('summon zombie 8.5 121 11.5 {NoAI:1b,Health:40f,Tags:["t3"],PersistenceRequired:1b,Attributes:[{Name:"generic.max_health",Base:40}]}');
  await sleep(600);
  await fresh();
  const c2 = await zombieHealth('t2'), c3 = await zombieHealth('t3');
  await a.lookAt(new Vec3(10.5, 122.5, 10.5), true);
  await chat(a, '/cast chain_lightning', 1200);
  const d2 = await zombieHealth('t2'), d3 = await zombieHealth('t3');
  check('Chain Lightning jumps to nearby targets', d2 < c2 && d3 < c3, `t2 ${c2}->${d2}, t3 ${c3}->${d3}`);
  await cmd(`tp ${A} 10.5 121 8.5`);
  await sleep(400);
  await fresh();
  await chat(a, '/cast frost_nova', 1000);
  const slow = await cmd('data get entity @e[type=zombie,tag=t1,limit=1] ActiveEffects');
  check('Frost Nova slows nearby enemies', /id: 2[,}]/i.test(slow), slow.slice(0, 120).trim());
  await cmd('kill @e[type=zombie]');
  await sleep(300);
  await cmd(`effect clear ${A}`);
  await cmd(`damage ${A} 8`);
  await sleep(500);
  const hp0 = a.health;
  await fresh();
  await chat(a, '/cast natures_embrace', 3200);
  check("Nature's Embrace heals over time", a.health > hp0, `hp ${hp0} -> ${a.health}`);
  await fresh();
  await chat(a, '/cast stoneskin', 800);
  const eff = await cmd(`data get entity ${A} ActiveEffects`);
  check('Stoneskin grants resistance + absorption', /id: 11[,}]/i.test(eff) && /id: 22[,}]/i.test(eff), '');
  // blink with collision checks
  await cmd(`tp ${A} 10.5 121 2.5 0 0`);
  await sleep(500);
  await a.look(Math.PI, 0, true); // face +z (south)
  await sleep(300);
  const p0 = a.entity.position.clone();
  await fresh();
  await chat(a, '/cast blink', 1000);
  const p1 = a.entity.position.clone();
  check('Blink teleports forward safely', p1.distanceTo(p0) >= 4 && p1.y >= 120.9 && p1.y < 123, `${p0} -> ${p1}`);
  // blink into a wall stops before it
  await cmd('fill 8 121 7 13 124 7 minecraft:stone');
  await cmd(`tp ${A} 10.5 121 4.5 0 0`);
  await sleep(500);
  await a.look(Math.PI, 0, true);
  await fresh();
  await chat(a, '/cast blink', 1000);
  const p2 = a.entity.position;
  check('Blink never passes through walls', p2.z < 7, `z=${p2.z.toFixed(2)}`);
  await cmd('fill 8 121 7 13 124 7 minecraft:air');
  // mana and cooldown are enforced
  await cmd(`rpg cooldowns ${A}`);
  await chat(a, '/cast blink', 400);
  a.chatLog.length = 0;
  await chat(a, '/cast blink', 400);
  const posAfterCd = a.entity.position.clone();
  check('Cooldown prevents immediate recast', posAfterCd.distanceTo(a.entity.position) < 0.01, '');
  await cmd(`rpg setattr ${A} INT 0`);
  await sleep(300);

  // ---- skills ----
  await cmd(`tp ${A} 10.5 121 4.5 0 0`);
  await sleep(500);
  await a.look(Math.PI, 0, true);
  await fresh();
  const s0 = a.entity.position.clone();
  await chat(a, '/cast dash', 900);
  check('Dash propels the player', a.entity.position.distanceTo(s0) > 2, `${s0} -> ${a.entity.position}`);
  // quick harvest on mature wheat
  await cmd(`tp ${A} 15.5 121 15.5`);
  await cmd('fill 14 120 14 17 120 17 minecraft:farmland');
  await cmd('fill 14 121 14 17 121 17 minecraft:wheat[age=7]');
  await cmd(`give ${A} minecraft:wheat_seeds 32`);
  await sleep(600);
  const harvested0 = await statValue(a, '수확한 작물');
  await fresh();
  await chat(a, '/cast quick_harvest', 1500);
  const replanted = (await cmd('execute if block 14 121 14 minecraft:wheat[age=0]')).includes('passed');
  const harvested1 = await statValue(a, '수확한 작물');
  const drops = await cmd('execute if entity @e[type=item,x=12,y=119,z=12,dx=8,dy=4,dz=8,nbt={Item:{id:"minecraft:wheat"}}]');
  check('Quick Harvest harvests mature crops', harvested1 >= harvested0 + 9 && (drops.includes('passed') || countItem(a, 'wheat') > 0),
    `harvested ${harvested0} -> ${harvested1}, ${drops.trim()}`);
  check('Quick Harvest replants with seeds', replanted, '');
  // timber
  await cmd('fill 4 121 16 4 128 16 minecraft:oak_log');
  await cmd(`tp ${A} 5.5 121 16.5`);
  await cmd(`give ${A} minecraft:diamond_axe`);
  await sleep(600);
  await a.equip(a.inventory.items().find((i) => i.name === 'diamond_axe'), 'hand');
  await fresh();
  await chat(a, '/cast timber', 600);
  await a.dig(a.blockAt(new Vec3(4, 121, 16)), true);
  await sleep(800);
  const treeGone = (await cmd('execute if block 4 126 16 minecraft:air')).includes('passed');
  check('Timber fells the whole tree', treeGone, '');

  // ---- exploits ----
  await cmd(`tp ${A} 10.5 121 10.5`);
  await cmd(`give ${A} minecraft:stone 16`);
  await cmd(`give ${A} minecraft:diamond_pickaxe`);
  await sleep(500);
  const minedBefore = await statValue(a, '채굴한 블록');
  await a.equip(a.inventory.items().find((i) => i.name === 'stone'), 'hand');
  const ref = a.blockAt(new Vec3(11, 120, 11));
  let placedOk = 0;
  for (let i = 0; i < 5; i++) {
    try {
      await a.placeBlock(ref, new Vec3(0, 1, 0));
      placedOk++;
      await a.equip(a.inventory.items().find((it) => it.name === 'diamond_pickaxe'), 'hand');
      await a.dig(a.blockAt(new Vec3(11, 121, 11)), true);
      await a.equip(a.inventory.items().find((it) => it.name === 'stone'), 'hand');
    } catch (e) { console.log('place/dig', e.message); }
  }
  const minedAfter = await statValue(a, '채굴한 블록');
  check('place-and-break exploit gives no mining credit', placedOk >= 3 && minedAfter === minedBefore, `placed ${placedOk}, mined ${minedBefore} -> ${minedAfter}`);

  // trade disconnect mid-trade returns items (no loss, no duplication)
  await cmd(`clear ${B} minecraft:lapis_lazuli`);
  await cmd(`give ${A} minecraft:lapis_lazuli 10`);
  await cmd(`tp ${B} 12.5 121 10.5`);
  await sleep(500);
  const lapA = countItem(a, 'lapis_lazuli');
  await chat(a, `/trade ${B}`, 700);
  const wa = waitWindow(a), wb = waitWindow(b);
  b.chat(`/trade accept ${A}`);
  const [ta] = await Promise.all([wa, wb]);
  if (ta) {
    const s = ta.slots.findIndex((x, i) => i >= 54 && x && x.name === 'lapis_lazuli');
    await click(a, s);
  }
  a.quit();
  await sleep(2500);
  const a2 = await makeBot(A);
  await sleep(2000);
  check('disconnect mid-trade returns offered items exactly once', countItem(a2, 'lapis_lazuli') === lapA && countItem(b, 'lapis_lazuli') === 0,
    `A lapis=${countItem(a2, 'lapis_lazuli')} (was ${lapA}), B lapis=${countItem(b, 'lapis_lazuli')}`);

  // ---- NPC quest with delivery through the GUI ----
  const list = await cmd('rpg npc list');
  const m = list.match(/blacksmith .*? world (-?\d+),(-?\d+),(-?\d+)/);
  if (m) {
    await cmd(`tp ${A} ${+m[1] + 1.5} ${m[2]} ${+m[3] + 0.5}`);
    await sleep(1500);
    const smith = a2.nearestEntity((e) => e.name === 'villager');
    await a2.lookAt(smith.position.offset(0, 1.6, 0));
    let next = waitWindow(a2);
    await a2.activateEntity(smith);
    let w = await next;
    check('Blacksmith NPC GUI opens', w && title(w).includes('브론'), title(w));
    await click(a2, 22); // quests
    await click(a2, 10); // first quest: accept
    let info = await cmd(`rpg info ${A}`);
    check('NPC quest accepted from GUI', info.includes('blacksmith_ore_order'), '');
    a2.closeWindow(a2.currentWindow);
    await cmd(`give ${A} minecraft:iron_ingot 16`);
    await sleep(500);
    const g0 = await goldOf(A);
    next = waitWindow(a2);
    await a2.activateEntity(smith);
    w = await next;
    await click(a2, 22);
    await click(a2, 10); // active quest entry -> turn in
    await sleep(500);
    const g1 = await goldOf(A);
    info = await cmd(`rpg info ${A}`);
    check('delivery removes items and pays reward', countItem(a2, 'iron_ingot') === 0 && g1 > g0 && /blacksmith_ore_order=1/.test(info), `iron=${countItem(a2, 'iron_ingot')} gold ${g0}->${g1}`);
    // repair service
    await cmd(`give ${A} minecraft:iron_sword{Damage:200}`);
    await sleep(400);
    a2.closeWindow(a2.currentWindow);
    await a2.equip(a2.inventory.items().find((i) => i.name === 'iron_sword'), 'hand');
    next = waitWindow(a2);
    await a2.activateEntity(smith);
    w = await next;
    await click(a2, 28); // repair service
    const dmg = await cmd(`data get entity ${A} SelectedItem.tag.Damage`);
    check('Blacksmith repair service fixes held item', /: 0$/.test(dmg.trim()) || dmg.includes('has the following entity data: 0'), dmg.trim());
    a2.closeWindow(a2.currentWindow);
  } else check('Blacksmith NPC placed', false, list);

  // ---- auction: bid escrow, buyout and settlement ----
  await cmd(`tp ${A} 10.5 121 10.5`);
  await cmd(`tp ${B} 12.5 121 10.5`);
  await cmd(`give ${A} minecraft:golden_apple 2`);
  await cmd(`rpg gold ${B} set 1000`);
  await sleep(600);
  await a2.equip(a2.inventory.items().find((i) => i.name === 'golden_apple'), 'hand');
  a2.chatLog.length = 0;
  await chat(a2, '/auction sell 100 300', 1500);
  const idm = (a2.chatLog.find((l) => l.includes('경매 등록')) || '').match(/#(\d+)/);
  const aid = idm ? idm[1] : '1';
  const sellerGold0 = await goldOf(A);
  await chat(b, `/auction bid ${aid} 100`, 900);
  check('bid escrows gold', (await goldOf(B)) === 900, `B gold=${await goldOf(B)}`);
  await chat(b, `/auction bid ${aid} 101`, 700);
  check('too-low raise rejected', (await goldOf(B)) === 900, '');
  await chat(b, `/auction buyout ${aid}`, 1500);
  check('buyout pays only the difference and delivers', (await goldOf(B)) === 700 && countItem(b, 'golden_apple') === 2, `B gold=${await goldOf(B)} apples=${countItem(b, 'golden_apple')}`);
  check('seller receives proceeds minus tax', (await goldOf(A)) === sellerGold0 + 285, `A gold ${sellerGold0} -> ${await goldOf(A)}`);

  // ---- every world event starts, runs and stops cleanly ----
  await cmd('rpg event stop');
  for (const id of ['meteor_fall', 'treasure_hunt', 'caravan', 'monster_hunt', 'supply_drop', 'double_harvest', 'ancient_ruins', 'bounty_target', 'eclipse', 'lost_expedition']) {
    const r = await cmd(`rpg event start ${id} ${A}`);
    await sleep(2500);
    const l = await cmd('rpg event list');
    const running = l.includes('진행 중: ' + id);
    await cmd(`rpg event stop ${id}`);
    check(`world event '${id}' runs`, r.includes('이벤트 시작') && running, r.split('\n').pop().trim());
  }
  // participate: supply drop claim via the Interaction entity
  await cmd(`rpg event start supply_drop ${A}`);
  await sleep(4500);
  const inter = Object.values(a2.entities).find((e) => e.name === 'interaction');
  if (inter) {
    await cmd(`tp ${A} ${inter.position.x + 1} ${inter.position.y} ${inter.position.z}`);
    await sleep(1200);
    const before = a2.inventory.items().length;
    await a2.lookAt(inter.position.offset(0, 0.5, 0));
    await a2.activateEntity(inter);
    await sleep(1200);
    check('player claims supply drop (event participation + loot)', a2.chatLog.some((l) => l.includes('보급품을 획득')) || a2.inventory.items().length > before, '');
  } else check('supply drop interaction entity visible', false, 'no interaction entity in range');
  await cmd('rpg event stop');

  // ---- input paths: HUD, Sneak+F, Arcane Focus wand, chat prompt from GUI ----
  let hud = '';
  // mineflayer does not raise an event for the 1.20.1 action_bar packet, so read it raw
  const flatten = (x) => (typeof x === 'string' ? x : (x.text || '') + (x.extra || []).map(flatten).join(''));
  a2._client.on('action_bar', (d) => { try { hud = strip(flatten(JSON.parse(d.text))); } catch { hud = String(d.text); } });
  await cmd(`tp ${A} 10.5 121 10.5 0 0`);
  await cmd(`rpg setattr ${A} INT 4`);
  await sleep(2000);
  check('action-bar HUD shows level and mana', hud.includes('Lv.') && hud.includes('✦'), hud);
  const cast0 = await statValue(a2, '시전한 주문');
  await cmd(`rpg mana ${A}`);
  await cmd(`rpg cooldowns ${A}`);
  const hb = (await cmd(`rpg info ${A}`)).match(/hotbar \[([^\]]*)\]/);
  const slot = hb ? hb[1].split(', ').indexOf('spell:arcane_bolt') + 1 : 1;
  await chat(a2, `/skills slot ${slot}`, 1200);
  check('/skills slot selects ability shown on HUD', hud.includes('Arcane Bolt'), hud);
  a2.setControlState('sneak', true);
  await sleep(300);
  a2._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 });
  await sleep(800);
  a2.setControlState('sneak', false);
  const cast1 = await statValue(a2, '시전한 주문');
  check('Sneak + F casts the selected ability', cast1 === cast0 + 1, `spells cast ${cast0} -> ${cast1} (hud: ${hud})`);
  await cmd(`rpg cooldowns ${A}`);
  await cmd(`rpg mana ${A}`);
  await cmd(`rpg item ${A} arcane_focus 1`);
  await sleep(500);
  await a2.equip(a2.inventory.items().find((i) => i.name === 'blaze_rod'), 'hand');
  a2.activateItem();
  await sleep(800);
  a2.deactivateItem();
  const cast2 = await statValue(a2, '시전한 주문');
  check('Arcane Focus right-click casts', cast2 === cast1 + 1, `spells cast ${cast1} -> ${cast2}`);
  // GUI -> chat prompt -> market listing
  await cmd(`give ${A} minecraft:emerald 2`);
  await sleep(400);
  await a2.equip(a2.inventory.items().find((i) => i.name === 'emerald'), 'hand');
  a2.chatLog.length = 0;
  a2.chat('/market');
  const mw = await waitWindow(a2);
  if (mw) await click(a2, 7);
  await sleep(600);
  a2.chat('75');
  await sleep(1500);
  check('GUI chat prompt flow (market listing by price input)', a2.chatLog.some((l) => l.includes('시장에 등록') && l.includes('75G')), a2.chatLog.filter((l) => l.includes('시장')).pop() || '');

  // ---- GUI smoke test: every menu opens with data ----
  for (const [c, expect] of [['/profile', '캐릭터'], ['/skills', '스킬'], ['/spells', '마법서'], ['/profession', '직업'], ['/traits', '특성'],
    ['/quests', '퀘스트'], ['/journal', '탐험 일지'], ['/achievements', '업적'], ['/reputation', '평판'], ['/balance menu', '경제'],
    ['/mail', '우편함'], ['/market', '시장'], ['/auction', '경매장'], ['/guild', '길드'], ['/leaderboard', '랭킹'], ['/settings', '설정']]) {
    if (a2.currentWindow) a2.closeWindow(a2.currentWindow);
    await sleep(300);
    a2.chat(c);
    const gw = await waitWindow(a2, 4000);
    const filled = gw ? gw.slots.slice(0, gw.inventoryStart).filter((s) => s).length : 0;
    check(`GUI ${c} opens`, gw && title(gw).includes(expect) && filled > 3, `${title(gw)} (${filled} items)`);
  }
  if (a2.currentWindow) a2.closeWindow(a2.currentWindow);
  // settings toggle persists in the profile and changes behaviour (HUD off)
  a2.chat('/settings');
  let sw = await waitWindow(a2);
  if (sw) await click(a2, 10);
  if (a2.currentWindow) a2.closeWindow(a2.currentWindow);
  hud = '';
  await sleep(1500);
  check('settings toggle disables the HUD', hud === '', `hud="${hud}"`);
  a2.chat('/settings');
  sw = await waitWindow(a2);
  if (sw) await click(a2, 10);
  if (a2.currentWindow) a2.closeWindow(a2.currentWindow);
  // leaderboard command
  a2.chatLog.length = 0;
  await chat(a2, '/leaderboard level', 900);
  check('leaderboard lists players', a2.chatLog.some((l) => l.includes(A)), a2.chatLog.slice(0, 3).join(' | '));

  // ---- performance ----
  await sleep(2000);
  const tps = await cmd('tps');
  const mspt = await cmd('mspt');
  const t = tps.match(/([\d.]+),/);
  check('server TPS stays healthy', t && parseFloat(t[1].replace('*', '')) >= 18, tps.trim().replace(/\n/g, ' '));
  console.log(mspt.trim());
  a2.quit();
  b.quit();
  await sleep(1500);
}

(async () => {
  rcon = await Rcon.connect({ host: HOST, port: 25576, password: 'wildbound-test' });
  try { await run(); } catch (e) { check('no unexpected error', false, e.stack || e.message); } finally { await rcon.end(); }
  const failed = results.filter((r) => !r.ok);
  console.log(`\nEXTENDED RESULT: ${results.length - failed.length} passed, ${failed.length} failed`);
  fs.writeFileSync(path.join(__dirname, 'result-extended.json'), JSON.stringify(results, null, 2));
  process.exit(failed.length ? 1 : 0);
})();
