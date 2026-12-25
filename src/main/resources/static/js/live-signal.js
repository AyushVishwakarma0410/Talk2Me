// Talk2Me live signal: waves surge when you type, send or receive.
(() => {
  const main = document.querySelector('.main');
  const feed = document.getElementById('feed');
  const badge = document.getElementById('badge');
  const input = document.getElementById('msgInput');
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;

  const canvas = document.createElement('canvas');
  canvas.className = 'signal';
  canvas.setAttribute('aria-hidden', 'true');
  main.prepend(canvas);
  const ctx = canvas.getContext('2d');

  let w = 0, h = 0, energy = 0, phase = 0, last = 0;
  const waves = [
    { color: '#5b3df5', amp: 22, len: .011, speed: 1 },
    { color: '#ff5d73', amp: 16, len: .017, speed: -1.4 },
    { color: '#2ec4b6', amp: 11, len: .025, speed: 2 },
  ];

  function draw(now = 0) {
    const dt = Math.min((now - last) / 1000, .05);
    last = now;
    const online = badge.classList.contains('on');
    phase += dt * (online ? 1.2 + energy * 4 : .25);
    energy *= Math.pow(.25, dt);

    ctx.clearRect(0, 0, w, h);
    for (const v of waves) {
      const amp = (online ? v.amp : 3) * (1 + energy * 2.2);
      ctx.beginPath();
      for (let x = 0; x <= w + 6; x += 6) {
        const y = h - 46 + Math.sin(x * v.len + phase * v.speed) * amp
          - (.6 + .4 * Math.sin(x * .004 + phase));
        x ? ctx.lineTo(x, y) : ctx.moveTo(x, y);
      }
      ctx.strokeStyle = v.color;
      ctx.globalAlpha = .45;
      ctx.lineWidth = 2;
      ctx.stroke();
      ctx.lineTo(w, h);
      ctx.lineTo(0, h);
      ctx.globalAlpha = .06;
      ctx.fillStyle = v.color;
      ctx.fill();
    }
    ctx.globalAlpha = 1;
    if (!still) requestAnimationFrame(draw);
  }

  new ResizeObserver(() => {
    const dpr = window.devicePixelRatio || 1;
    w = feed.offsetWidth;
    h = feed.offsetHeight;
    canvas.style.top = feed.offsetTop + 'px';
    canvas.style.height = h + 'px';
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    if (still) draw();
  }).observe(feed);

  const surge = n => { energy = Math.min(energy + n, 1); };
  input.addEventListener('input', () => surge(.12));

  new MutationObserver(records => {
    const added = records.flatMap(r => [...r.addedNodes])
      .filter(n => n.classList && n.classList.contains('msg'));
    if (added.length && added.length <= 2) {
      added.forEach(n => n.classList.add('fresh'));
      surge(.9);
    }
  }).observe(feed, { childList: true });

  draw();
})();