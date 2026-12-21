(() => {
  const canvas = document.getElementById('phase-art');
  const toggle = document.getElementById('motion-toggle');
  if (!canvas || !toggle) return;
  const ctx = canvas.getContext('2d', { alpha: true });
  if (!ctx) return;
  const hero = canvas.parentElement;
  const preference = matchMedia('(prefers-reduced-motion: reduce)');
  let paused = preference.matches, width = 0, height = 0, dpr = 1;
  let visible = true;
  let time = 0, last = 0, frame = 0, targetX = 0, targetY = 0, tiltX = 0, tiltY = 0;
  const tau = Math.PI * 2;
  const particles = Array.from({length: 105}, (_, i) => ({
    angle: i * 2.399963, radius: 1.12 + ((i * 37) % 100) / 110,
    lift: Math.sin(i * 71.3), size: .5 + (i % 4) * .27
  }));
  function resize() {
    const rect = hero.getBoundingClientRect();
    width = rect.width; height = rect.height;
    dpr = Math.min(devicePixelRatio || 1, 2);
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    if (paused) draw();
  }
  function point(t, q) {
    const twist = 2 * t + time * .38;
    const radius = 2.82 + q * .39 * Math.cos(twist);
    let x = radius * Math.cos(t);
    let y = .76 * Math.sin(t) + .19 * Math.sin(3*t - time * .55)
      + q * .44 * Math.sin(twist);
    let z = .9 * Math.sin(t) + q * .18 * Math.cos(twist);
    const ax = tiltX * .17 + .12 * Math.sin(time * .25);
    const ay = tiltY * .22;
    const xx = x * Math.cos(ay) + z * Math.sin(ay);
    z = -x * Math.sin(ay) + z * Math.cos(ay);
    const yy = y * Math.cos(ax) - z * Math.sin(ax);
    z = y * Math.sin(ax) + z * Math.cos(ax);
    const perspective = 5.8 / (5.8 - z * .42);
    const scale = Math.min(width / (width < 700 ? 6.4 : 7.35), height / 3.75);
    return [width * .5 + xx * scale * perspective, height * (width < 700 ? .70 : .72) + yy * scale * perspective * (width < 700 ? 2.15 : 1)];
  }
  function draw() {
    if (!width || !height) return;
    ctx.clearRect(0, 0, width, height);
    tiltX += (targetX - tiltX) * .055;
    tiltY += (targetY - tiltY) * .055;
    const glow = ctx.createRadialGradient(width*.5,height*.68,0,width*.5,height*.68,width*.44);
    glow.addColorStop(0,'rgba(109,65,210,.17)');
    glow.addColorStop(.55,'rgba(58,64,171,.07)');
    glow.addColorStop(1,'rgba(10,12,30,0)');
    ctx.fillStyle = glow; ctx.fillRect(0,height*.32,width,height*.68);
    const gradient = ctx.createLinearGradient(width*.08,0,width*.92,0);
    gradient.addColorStop(0,'#4de9e0');
    gradient.addColorStop(.27,'#64a9ff');
    gradient.addColorStop(.54,'#a189ff');
    gradient.addColorStop(.78,'#ed83e7');
    gradient.addColorStop(1,'#ffb7cb');
    ctx.globalCompositeOperation = 'lighter';
    ctx.strokeStyle = gradient;
    // A continuous surface woven from fine, independently projected strands.
    const strands = width < 700 ? 38 : 76;
    const segments = 190;
    for (let j = 0; j < strands; j++) {
      const q = -1 + 2*j/(strands-1);
      ctx.beginPath();
      for (let k = 0; k <= segments; k++) {
        const t = tau * k / segments;
        const [x,y] = point(t,q);
        if (k === 0) ctx.moveTo(x,y); else ctx.lineTo(x,y);
      }
      ctx.globalAlpha = .32 + .27 * Math.pow(Math.abs(q), 5);
      ctx.lineWidth = .7;
      ctx.stroke();
    }
    // Bright edges give the ribbon a soft, luminous outline.
    for (const q of [-1,1]) {
      ctx.beginPath();
      for (let k=0;k<=segments;k++) {
        const [x,y] = point(tau*k/segments,q);
        if (!k) ctx.moveTo(x,y); else ctx.lineTo(x,y);
      }
      ctx.globalAlpha = .45; ctx.lineWidth = 1.1;
      ctx.shadowColor = '#aa8dff'; ctx.shadowBlur = 12; ctx.stroke();
      ctx.shadowBlur = 0;
    }
    ctx.fillStyle = '#b9c4ff';
    for (const p of particles) {
      const t = p.angle + time * .035;
      const [x,y] = point(t, p.lift * p.radius * 2.1);
      const a = .12 + .36 * ( .5 + .5 * Math.sin(p.angle + time * .7));
      ctx.globalAlpha = a;
      ctx.beginPath(); ctx.arc(x,y,p.size,0,tau); ctx.fill();
    }
    ctx.globalAlpha = 1; ctx.globalCompositeOperation = 'source-over';
  }
  function tick(stamp) {
    if (paused || document.hidden || !visible) { frame = 0; last = 0; return; }
    if (last && stamp-last < 25) { frame = requestAnimationFrame(tick); return; }
    if (last) time += Math.min((stamp-last)/1000, .06);
    last = stamp; draw(); frame = requestAnimationFrame(tick);
  }
  function update() {
    toggle.setAttribute('aria-pressed', String(paused));
    toggle.setAttribute('aria-label', paused ? 'Play animation' : 'Pause animation');
    toggle.querySelector('span').textContent = paused ? '▶' : 'Ⅱ';
    if (frame) cancelAnimationFrame(frame);
    frame = 0; last = 0;
    if (!paused && !document.hidden && visible) frame = requestAnimationFrame(tick); else draw();
  }
  toggle.addEventListener('click', () => { paused = !paused; update(); });
  hero.addEventListener('pointermove', event => {
    if (event.pointerType === 'touch' || paused) return;
    const r = hero.getBoundingClientRect();
    targetX = (event.clientX-r.left)/r.width*2-1;
    targetY = (event.clientY-r.top)/r.height*2-1;
  });
  hero.addEventListener('pointerleave', () => { targetX = targetY = 0; });
  preference.addEventListener('change', event => { paused = event.matches; update(); });
  document.addEventListener('visibilitychange', update);
  new IntersectionObserver(entries => { visible = entries[0].isIntersecting; update(); }).observe(hero);
  new ResizeObserver(resize).observe(hero);
  resize(); update();
})();
