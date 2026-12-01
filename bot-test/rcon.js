// Usage: node rcon.js "command one" "command two" ...
// Connects to the Wildbound test server RCON (port 25576) and prints each response.
const { Rcon } = require('rcon-client');

(async () => {
  const rcon = await Rcon.connect({ host: '127.0.0.1', port: Number(process.env.RCON_PORT || 25576), password: process.env.RCON_PASS || 'wildbound-test' });
  for (const cmd of process.argv.slice(2)) {
    const res = await rcon.send(cmd);
    console.log(`> ${cmd}\n${res.replace(/§./g, '')}`);
  }
  await rcon.end();
})().catch((e) => { console.error('RCON error:', e.message); process.exit(1); });
