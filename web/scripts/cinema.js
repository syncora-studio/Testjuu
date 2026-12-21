(() => {
  const poster = document.querySelector('.cinema-poster');
  const toggle = document.getElementById('motion-toggle');
  if (!poster || !toggle) return;
  const preference = matchMedia('(prefers-reduced-motion: reduce)');
  let paused = preference.matches;
  function update() {
    document.documentElement.classList.toggle('motion-paused', paused);
    toggle.setAttribute('aria-pressed', String(paused));
    toggle.setAttribute('aria-label', paused ? 'Play animation' : 'Pause animation');
    toggle.querySelector('span').textContent = paused ? '▶' : 'Ⅱ';
    if (paused) {
      poster.style.removeProperty('--tilt-x');
      poster.style.removeProperty('--tilt-y');
    }
  }
  toggle.addEventListener('click', () => { paused = !paused; update(); });
  poster.addEventListener('pointermove', event => {
    if (paused || event.pointerType !== 'mouse') return;
    const r = poster.getBoundingClientRect();
    poster.style.setProperty('--tilt-x', (0.5 - (event.clientY-r.top)/r.height)*2 + 'deg');
    poster.style.setProperty('--tilt-y', ((event.clientX-r.left)/r.width - 0.5)*2 + 'deg');
  });
  poster.addEventListener('pointerleave', () => {
    poster.style.removeProperty('--tilt-x'); poster.style.removeProperty('--tilt-y');
  });
  preference.addEventListener('change', event => { paused = event.matches; update(); });
  update();
})();
