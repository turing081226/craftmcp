// Diagnostic: prints raw action-bar related packets received by a bot for 6 seconds.
const mineflayer = require('mineflayer');
const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25566, username: 'WbProbe', version: '1.20.1', auth: 'offline' });
bot._client.on('packet', (data, meta) => {
  if (['action_bar', 'system_chat', 'set_title_text', 'profileless_chat'].includes(meta.name)) {
    console.log(meta.name, JSON.stringify(data).slice(0, 200));
  }
});
bot.on('actionBar', (m) => console.log('EVENT actionBar', m.toString()));
bot.once('spawn', () => setTimeout(() => { bot.quit(); process.exit(0); }, 6000));
