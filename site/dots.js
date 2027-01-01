(function () {
  const canvas = document.getElementById('heroDotCanvas');
  if (!canvas) return;
  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const spacing = 26;
  const baseR = 1.45;
  let width = 0;
  let height = 0;
  let clusters = [];
  let lastSpawn = 0;
  let raf = null;
  let inView = true;

  if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver(
      (entries) => {
        const visible = entries.some((e) => e.isIntersecting);
        if (visible && !inView) {
          inView = true;
          lastSpawn = performance.now();
          if (!raf) raf = requestAnimationFrame(tick);
        } else if (!visible) {
          inView = false;
        }
      },
      { threshold: 0 }
    );
    io.observe(canvas);
  }

  function resize() {
    const rect = canvas.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    width = rect.width || window.innerWidth;
    height = rect.height || 520;
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function spawn(now) {
    const amber = Math.random() < 0.65;
    clusters.push({
      x: 40 + Math.random() * Math.max(80, width - 80),
      y: 40 + Math.random() * Math.max(80, height - 80),
      r: 80 + Math.random() * 80,
      start: now,
      dur: 3200 + Math.random() * 2000,
      amber,
      peak: amber ? 0.72 : 0.42,
    });
    if (clusters.length > 5) clusters.shift();
  }

  function tick(now) {
    if (!inView || document.hidden) {
      raf = null;
      return;
    }
    if (now - lastSpawn > 1300) {
      spawn(now);
      lastSpawn = now;
    }
    clusters = clusters.filter((c) => now - c.start < c.dur);
    ctx.clearRect(0, 0, width, height);

    const ox = (width % spacing) / 2;
    const oy = (height % spacing) / 2;
    for (let y = oy; y <= height; y += spacing) {
      for (let x = ox; x <= width; x += spacing) {
        let a = 0;
        let s = 0;
        for (let i = 0; i < clusters.length; i++) {
          const c = clusters[i];
          const d = Math.hypot(x - c.x, y - c.y);
          if (d >= c.r) continue;
          const p = (now - c.start) / c.dur;
          const f = 1 - d / c.r;
          const g = f * f * Math.sin(p * Math.PI) * c.peak;
          if (c.amber ? g > a : g > s) {
            if (c.amber) a = g; else s = g;
          }
        }
        const total = Math.min(1, a + s);
        const r = baseR + total * 1.1;
        if (a > 0.02 && a >= s) {
          ctx.fillStyle = `rgba(255, 159, 46, ${(0.12 + a * 0.85).toFixed(3)})`;
        } else if (s > 0.02) {
          ctx.fillStyle = `rgba(182, 194, 210, ${(0.12 + s * 0.65).toFixed(3)})`;
        } else {
          ctx.fillStyle = 'rgba(154, 168, 186, 0.12)';
        }
        ctx.beginPath();
        ctx.arc(x, y, r, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    raf = requestAnimationFrame(tick);
  }

  let resizeTimer = null;
  resize();
  window.addEventListener('resize', () => {
    if (resizeTimer) clearTimeout(resizeTimer);
    resizeTimer = setTimeout(resize, 120);
  });
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && inView && !raf) {
      lastSpawn = performance.now();
      raf = requestAnimationFrame(tick);
    }
  });
  const t0 = performance.now();
  spawn(t0);
  spawn(t0 - 1100);
  lastSpawn = t0;
  raf = requestAnimationFrame(tick);
})();
