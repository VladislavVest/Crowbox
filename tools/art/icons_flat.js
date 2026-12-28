// Плоские значки: одна картинка-маска (белое на прозрачном), цвет даёт приложение.
// Простые знаки взяты из Material Icons (Google, Apache 2.0), папки и гнездо нарисованы для Crowbox.
// node icons_flat.js <куда положить png>; нужны пакеты playwright и @material-design-icons/svg
const fs = require('fs'), path = require('path');
const CELL = 144, COLS = 10;
const cut = (d, w) => w ? `<path d="${d}" fill="none" stroke="#000" stroke-width="${w}"/>` : `<path d="${d}" fill="#000"/>`;
const fill = d => `<path d="${d}" fill="#fff"/>`;
const line = (d, w) => `<path d="${d}" fill="none" stroke="#fff" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;
const EGG = 'M24 8c5 0 8 6 8 11a8 8 0 0 1-16 0c0-5 3-11 8-11z';
const NEST = fill('M4 26h40c0 9-8 16-20 16S4 35 4 26z') + cut('M9 32l10 5M20 29l-6 9M27 38l12-7M24 31l9 6', 2);
const own = {
  '🎬': fill('M6 20h36v22H6z') + fill('M5 9l34-6 2 9-34 6z') + cut('M20 25l10 6-10 6z') + cut('M13 6l6 11M24 4l6 11', 3),
  '📚': fill('M4 9c8-3 14-2 19 2v31c-5-4-11-5-19-2zM44 9c-8-3-14-2-19 2v31c5-4 11-5 19-2z'),
  '🎧': fill('M17 8l24-5v28a7 6 0 1 1-5-6V13l-14 3v20a7 6 0 1 1-5-6z'),
  '🎮': fill('M12 13h24c8 0 10 24 5 26-4 1-7-7-10-7H17c-3 0-6 8-10 7-5-2-3-26 5-26z') + cut('M12 22h10M17 17v10', 3.4) + cut('M30.6 19.5a2.4 2.4 0 1 0 4.800 0 2.400 2.400 0 1 0-4.800 0M34.600 25a2.400 2.400 0 1 0 4.800 0 2.400 2.400 0 1 0-4.800 0'),
  '🍜': fill('M4 22h40c0 10-6 16-11 18v3H15v-3C10 38 4 32 4 22z') + line('M15 17c-4-5 4-7 0-13M25 17c-4-5 4-7 0-13M35 17c-4-5 4-7 0-13', 3),
  '🛍': fill('M7 16h34l3 27H4z') + line('M16 21v-8a8 8 0 0 1 16 0v8', 3.4),
  '🪹': NEST + line('M6 24l5-4M16 24l3-5M30 24l-2-5M42 24l-5-4', 2.4),
  '🪺': `<g transform="translate(-9 7)">${fill(EGG)}</g><g transform="translate(9 7)">${fill(EGG)}</g>` + NEST,
  '💎': fill('M12 8h24l8 11-20 23L4 19z') + cut('M4 19h40M17 19l7 22 7-22M17 19l3-11M31 19l-3-11', 2),
  '🏰': fill('M6 14V6h5v4h4V6h5v14h8V6h5v4h4V6h5v36H6z') + cut('M20 42V33a4 4 0 0 1 8 0v9zM12 18h3v7h-3zM33 18h3v7h-3z'),
  '🪶': fill('M42 5C25 6 11 17 11 33l-6 9 3 2 6-8c17-1 27-13 28-31z') + cut('M14 35L33 15M20 21l1 8M27 15l1 6M29 28l-8 1', 2),
  '🔮': fill('M24 4a16 16 0 1 0 .1 0zM12 37h24l4 7H8z') + cut('M16 16a9 9 0 0 1 7-6', 2.6),
  '🪙': fill('M24 4a20 20 0 1 0 .1 0z') + cut('M24 10a14 14 0 1 0 .1 0z', 2.4) + cut('M24 15l3 6 7 1-5 4 1 7-6-3-6 3 1-7-5-4 7-1z'),
  '🔑': fill('M14 13a11 11 0 1 0 10 15h6v6h7v-6h7v-7H24a11 11 0 0 0-10-8z') + cut('M14 20a4 4 0 1 0 .1 0z'),
  '💍': line('M24 20a11 11 0 1 0 .1 0z', 5) + fill('M16 5h16l5 6-13 10L11 11z') + cut('M11 11h26', 1.6),
  '👑': fill('M4 12l10 9L24 6l10 15 10-9-4 24H8zM8 38h32v5H8z'),
  '🎃': fill('M22 4h6l-1 7h-5zM24 11c6-3 21-1 21 15S32 44 24 42C16 44 3 42 3 26S18 8 24 11z') + cut('M12 20l8 5h-9zM36 20l-8 5h9zM11 30h26c-3 8-23 8-26 0z') + `<path d="M20 29h4v3h-4z" fill="#fff"/>`,
};
const lib = {
  '💼': 'work', '💳': 'credit_card', '💡': 'lightbulb', '✨': 'auto_fix_normal', '😂': 'sentiment_very_satisfied', '📦': 'inventory_2',
  '🧠': 'psychology', '📸': 'photo_camera', '🎨': 'palette', '🌐': 'public', '🔔': 'notifications', '🔒': 'lock', '🔄': 'sync', '🧡': 'favorite',
  '❓': 'help', '💬': 'chat_bubble', '🔍': 'search', '🧹': 'cleaning_services', '🔁': 'repeat', '🎲': 'casino', '📊': 'bar_chart',
  '🗑': 'delete', '⏰': 'alarm', '✏': 'edit', '🗂': 'folder', '📂': 'folder_open', '📤': 'share', '⚠': 'warning', '🔓': 'lock_open', '🔗': 'link',
  '🖼': 'image', '📞': 'call', '🩺': 'monitor_heart', '🔳': 'qr_code_2', '🔬': 'biotech', '📌': 'push_pin', '📅': 'event', '👍': 'thumb_up', '⭐': 'star',
  '⏳': 'hourglass_bottom', '🛡': 'shield', '🛠': 'build', '🗺': 'map', '🔋': 'battery_charging_full', '📝': 'edit_note', '📖': 'menu_book',
  '🏆': 'emoji_events', '🌍': 'language', '❄': 'ac_unit', '✋': 'pan_tool', '⚡': 'bolt', '⚙': 'settings', '⏹': 'stop', '⏱': 'timer', '📄': 'description',
  '✈': 'send', '✓': 'check', '↩': 'undo', '⬇': 'download', '▶': 'play_arrow', '✕': 'close', '↕': 'swap_vert', '☰': 'menu', '＋': 'add',
  '›': 'chevron_right', '▼': 'expand_more', '▲': 'expand_less', '🎓': 'school', '💪': 'fitness_center', '🌲': 'park',
};
const all = Object.entries({ ...own, ...lib });
const dir = path.join(require.resolve('@material-design-icons/svg/package.json'), '../filled');
// вырезы делаются маской: чёрное на ней становится прозрачным
const cells = all.map(([, v], i) => {
  const box = /^</.test(v) ? 48 : 24, body = box === 48 ? v : fs.readFileSync(`${dir}/${v}.svg`, 'utf8').replace(/^[^]*?<svg[^>]*>|<\/svg>/g, '');
  const k = (CELL - 12) / box, x = i % COLS * CELL + 6, y = Math.floor(i / COLS) * CELL + 6;
  return `<mask id="m${i}" maskUnits="userSpaceOnUse" x="0" y="0" width="${box}" height="${box}"><g fill="#fff">${body}</g></mask><g transform="translate(${x} ${y}) scale(${k})"><rect width="${box}" height="${box}" fill="#fff" mask="url(#m${i})"/></g>`;
});
const W = COLS * CELL, H = Math.ceil(all.length / COLS) * CELL;
(async () => {
  const b = await require('playwright').chromium.launch();
  const p = await b.newPage({ viewport: { width: W, height: H } });
  await p.setContent(`<body style="margin:0"><svg width="${W}" height="${H}" style="display:block">${cells.join('')}</svg>`);
  await p.screenshot({ path: process.argv[2], omitBackground: true });
  await b.close();
  console.log(all.map(([e]) => `"${e}"`).join(', '));
})();
