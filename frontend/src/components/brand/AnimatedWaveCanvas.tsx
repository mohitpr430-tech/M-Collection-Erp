import { useEffect, useRef } from 'react';

/**
 * GPU-friendly, low-CPU flowing blue particle/ribbon wave canvas
 * inspired by enterprise inventory movement & digital logistics.
 * Automatically pauses/renders static frame when prefers-reduced-motion is set.
 */
export function AnimatedWaveCanvas() {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    let rafId = 0;
    let time = 0;

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = canvas.getBoundingClientRect();
      canvas.width = Math.max(1, Math.floor(rect.width * dpr));
      canvas.height = Math.max(1, Math.floor(rect.height * dpr));
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };

    resize();
    window.addEventListener('resize', resize);

    const draw = () => {
      const w = canvas.clientWidth;
      const h = canvas.clientHeight;
      ctx.clearRect(0, 0, w, h);

      // Subtle ambient radial glow
      const glow = ctx.createRadialGradient(w * 0.45, h * 0.58, 20, w * 0.45, h * 0.58, w * 0.65);
      glow.addColorStop(0, 'rgba(23, 105, 255, 0.20)');
      glow.addColorStop(0.5, 'rgba(56, 189, 248, 0.06)');
      glow.addColorStop(1, 'rgba(5, 7, 11, 0)');
      ctx.fillStyle = glow;
      ctx.fillRect(0, 0, w, h);

      // Layered flowing wave mesh lines
      const lines = 22;
      for (let i = 0; i < lines; i++) {
        const progress = i / (lines - 1);
        ctx.beginPath();
        const baseY = h * (0.48 + progress * 0.34);
        const amp = 26 + Math.sin(progress * Math.PI) * 34;
        const freq = 0.0045 + progress * 0.0018;
        const phase = time * (0.65 + progress * 0.25) + i * 0.22;

        for (let x = -10; x <= w + 10; x += 14) {
          const y =
            baseY +
            Math.sin(x * freq + phase) * amp +
            Math.cos(x * freq * 0.55 - phase * 0.7) * (amp * 0.45);
          if (x === -10) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }

        const alpha = 0.06 + Math.sin(progress * Math.PI) * 0.22;
        ctx.strokeStyle = i % 3 === 0
          ? `rgba(56, 189, 248, ${alpha})`
          : `rgba(35, 139, 255, ${alpha})`;
        ctx.lineWidth = i % 4 === 0 ? 1.5 : 0.9;
        ctx.stroke();
      }

      // Subtle glowing nodes along primary wave
      for (let n = 0; n < 14; n++) {
        const nx = ((n / 13) * w + time * 14) % (w + 40) - 20;
        const ny = h * 0.62 + Math.sin(nx * 0.005 + time * 0.8) * 36;
        ctx.beginPath();
        ctx.arc(nx, ny, 1.8, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(125, 211, 252, 0.55)';
        ctx.fill();
      }

      if (!reducedMotion) {
        time += 0.014;
        rafId = window.requestAnimationFrame(draw);
      }
    };

    draw();
    return () => {
      window.removeEventListener('resize', resize);
      if (rafId) window.cancelAnimationFrame(rafId);
    };
  }, []);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      style={{
        position: 'absolute',
        inset: 0,
        width: '100%',
        height: '100%',
        pointerEvents: 'none',
      }}
    />
  );
}
