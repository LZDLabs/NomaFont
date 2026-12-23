// Ajudas do kit do Noma, disponíveis em todo app que ele cria. O resumo que o modelo lê está em apps.txt.
// Fica numa função para o app poder ter variáveis com os mesmos nomes sem dar conflito.
(() => {
function cor(nome) {
  return getComputedStyle(document.documentElement).getPropertyValue(nome).trim() || nome;
}
// O canvas não entende var(--x); aqui passa a entender.
for (const campo of ['fillStyle', 'strokeStyle', 'shadowColor']) {
  const original = Object.getOwnPropertyDescriptor(CanvasRenderingContext2D.prototype, campo);
  Object.defineProperty(CanvasRenderingContext2D.prototype, campo, {
    get: original.get,
    set(v) { original.set.call(this, typeof v === 'string' ? v.replace(/var\((--[\w-]+)\)/g, (_, n) => cor(n)) : v); },
  });
}
// Canvas nítido do tamanho que a tela reservou; devolve ctx e as medidas para desenhar.
function palco(canvas) {
  canvas = canvas || document.querySelector('canvas');
  const r = canvas.getBoundingClientRect(), d = window.devicePixelRatio || 1;
  canvas.width = Math.round(r.width * d);
  canvas.height = Math.round(r.height * d);
  const ctx = canvas.getContext('2d');
  ctx.scale(d, d);
  return { ctx, w: r.width, h: r.height };
}
// Chama fn('cima' | 'baixo' | 'esquerda' | 'direita') no deslize e nas setas do teclado.
function deslize(el, fn) {
  let x, y;
  el.style.touchAction = 'none';
  el.addEventListener('pointerdown', e => { x = e.clientX; y = e.clientY; });
  el.addEventListener('pointermove', e => {
    if (x === undefined) return;
    const dx = e.clientX - x, dy = e.clientY - y;
    if (Math.max(Math.abs(dx), Math.abs(dy)) < 24) return;
    fn(Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 'direita' : 'esquerda') : (dy > 0 ? 'baixo' : 'cima'));
    x = e.clientX; y = e.clientY;
  });
  window.addEventListener('pointerup', () => { x = undefined; });
  const teclas = { ArrowUp: 'cima', ArrowDown: 'baixo', ArrowLeft: 'esquerda', ArrowRight: 'direita' };
  window.addEventListener('keydown', e => { if (teclas[e.key]) fn(teclas[e.key]); });
}
// Peças prontas de jogo: emoji com brilho, corpo de cobra e faíscas.
function figura(ctx, emoji, x, y, tamanho, giro = 0) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(giro);
  ctx.font = tamanho + 'px system-ui';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.shadowColor = cor('--cor');
  ctx.shadowBlur = tamanho / 3;
  ctx.fillStyle = '#fff';
  ctx.fillText(emoji, 0, tamanho * .06);
  ctx.restore();
}
function corpo(ctx, pontos, largura) {
  if (!pontos.length) return;
  const cabeca = pontos[0], antes = pontos[1] || { x: cabeca.x - 1, y: cabeca.y };
  ctx.save();
  ctx.lineCap = ctx.lineJoin = 'round';
  ctx.shadowColor = cor('--cor');
  ctx.shadowBlur = largura / 2;
  const tinta = ctx.createLinearGradient(cabeca.x, cabeca.y, pontos[pontos.length - 1].x + 1, pontos[pontos.length - 1].y + 1);
  tinta.addColorStop(0, cor('--cor'));
  tinta.addColorStop(1, cor('--cor2'));
  ctx.strokeStyle = tinta;
  ctx.lineWidth = largura * .84;
  ctx.beginPath();
  pontos.forEach((p, i) => {
    const a = pontos[i - 1];
    // Quem atravessa a parede não pode riscar a tela inteira.
    if (a && Math.hypot(p.x - a.x, p.y - a.y) < largura * 2.5) ctx.lineTo(p.x, p.y);
    else { ctx.moveTo(p.x, p.y); ctx.lineTo(p.x + .01, p.y); }
  });
  ctx.stroke();
  ctx.shadowBlur = 0;
  let g = Math.atan2(cabeca.y - antes.y, cabeca.x - antes.x);
  if (Math.hypot(cabeca.x - antes.x, cabeca.y - antes.y) > largura * 2.5) g += Math.PI;
  ctx.translate(cabeca.x, cabeca.y);
  ctx.rotate(g);
  for (const lado of [-1, 1]) {
    ctx.fillStyle = '#fff';
    ctx.beginPath(); ctx.arc(largura * .12, lado * largura * .2, largura * .16, 0, 7); ctx.fill();
    ctx.fillStyle = '#111';
    ctx.beginPath(); ctx.arc(largura * .17, lado * largura * .2, largura * .08, 0, 7); ctx.fill();
  }
  ctx.restore();
}
const _faiscas = [];
function estouro(x, y, tinta = cor('--cor2')) {
  for (let i = 0; i < 16; i++) {
    const g = Math.random() * 7, v = 40 + Math.random() * 160;
    _faiscas.push({ x, y, vx: Math.cos(g) * v, vy: Math.sin(g) * v, fim: performance.now() + 500, tinta });
  }
}
function faiscas(ctx) {
  const agora = performance.now();
  for (let i = _faiscas.length; i--;) {
    const f = _faiscas[i], falta = (f.fim - agora) / 500;
    if (falta <= 0) { _faiscas.splice(i, 1); continue; }
    ctx.globalAlpha = falta;
    ctx.fillStyle = f.tinta;
    ctx.beginPath(); ctx.arc(f.x + f.vx * (1 - falta) / 2, f.y + f.vy * (1 - falta) / 2, 4 * falta + 1, 0, 7); ctx.fill();
  }
  ctx.globalAlpha = 1;
}
function aviso(texto) {
  document.querySelector('.aviso')?.remove();
  const el = document.createElement('div');
  el.className = 'aviso';
  el.setAttribute('role', 'status');
  el.textContent = texto;
  document.body.append(el);
  setTimeout(() => el.remove(), 2500);
}
document.addEventListener('DOMContentLoaded', () => {
  const caixa = document.createElement('div');
  caixa.style.cssText = 'display:flex;flex-direction:column;row-gap:1px;position:absolute';
  caixa.append(document.createElement('i'), document.createElement('i'));
  document.body.append(caixa);
  if (caixa.scrollHeight !== 1) document.documentElement.classList.add('sem-gap');
  caixa.remove();
});
Object.assign(window, { cor, palco, deslize, figura, corpo, estouro, faiscas, aviso });
})();
