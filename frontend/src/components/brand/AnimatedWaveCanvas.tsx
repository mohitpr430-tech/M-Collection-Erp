import { useEffect, useRef } from 'react';

/**
 * Multi-layered neon-lime flowing light ribbons & particle mesh on deep black
 * (#050706), matching Screenshot C with GPU-friendly throttled animation.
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
    let lastDraw = 0;

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = canvas.getBoundingClientRect();
      canvas.width = Math.max(1, Math.floor(rect.width * dpr));
      canvas.height = Math.max(1, Math.floor(rect.height * dpr));
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };

    resize();
    window.addEventListener('resize', resize);

    const draw = (now: number) => {
      if (!reducedMotion && lastDraw && now - lastDraw < 28) {
        rafId = window.requestAnimationFrame(draw);
        return;
      }
      lastDraw = now;

      const w = canvas.clientWidth;
      const h = canvas.clientHeight;
      ctx.clearRect(0, 0, w, h);

      // Diagonal luminous lime glow across middle-left & bottom-right
      const g1 = ctx.createRadialGradient(w * 0.44, h * 0.50, 10, w * 0.44, h * 0.50, w * 0.45);
      g1.addColorStop(0, 'rgba(217, 255, 0, 0.14)');
      g1.addColorStop(0.5, 'rgba(185, 230, 0, 0.05)');
      g1.addColorStop(1, 'rgba(5, 7, 6, 0)');
      ctx.fillStyle = g1;
      ctx.fillRect(0, 0, w, h);

      const g2 = ctx.createRadialGradient(w * 0.92, h * 0.88, 10, w * 0.92, h * 0.88, w * 0.35);
      g2.addColorStop(0, 'rgba(217, 255, 0, 0.16)');
      g2.addColorStop(1, 'rgba(5, 7, 6, 0)');
      ctx.fillStyle = g2;
      ctx.fillRect(0, 0, w, h);

      // Sweeping diagonal wave mesh (lower-left -> center -> upper-right)
      const ribbonCount = 28;
      for (let i = 0; i < ribbonCount; i++) {
        const p = i / (ribbonCount - 1);
        ctx.beginPath();
        const yOffset = (p - 0.5) * 180;
        const amp = 32 + Math.sin(p * Math.PI) * 44;
        const freq = 0.0038 + p * 0.0012;
        const phase = time * (0.55 + p * 0.2) + i * 0.18;

        for (let x = -20; x <= w + 20; x += 14) {
          const diag = h * 0.78 - (x / Math.max(w, 1)) * (h * 0.56);
          const y =
            diag +
            yOffset +
            Math.sin(x * freq + phase) * amp +
            Math.cos(x * freq * 0.5 - phase * 0.65) * (amp * 0.4);
          if (x === -20) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }

        const alpha = 0.04 + Math.sin(p * Math.PI) * 0.22;
        ctx.strokeStyle = i % 4 === 0
          ? `rgba(217, 255, 0, ${alpha})`
          : `rgba(185, 230, 0, ${alpha * 0.85})`;
        ctx.lineWidth = i % 6 === 0 ? 1.6 : 0.85;
        ctx.stroke();
      }

      // Secondary lower-left to bottom-right ribbon
      for (let j = 0; j < 12; j++) {
        const p = j / 11;
        ctx.beginPath();
        for (let x = -20; x <= w + 20; x += 16) {
          const base = h * 0.66 + (x / Math.max(w, 1)) * (h * 0.24) + (p - 0.5) * 90;
          const y = base + Math.sin(x * 0.0045 - time * 0.6 + j * 0.3) * 28;
          if (x === -20) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.strokeStyle = `rgba(217, 255, 0, ${0.05 + Math.sin(p * Math.PI) * 0.14})`;
        ctx.lineWidth = j % 3 === 0 ? 1.4 : 0.75;
        ctx.stroke();
      }

      // Soft glowing particles
      for (let n = 0; n < 22; n++) {
        const nx = ((n / 21) * w + time * 12) % (w + 40) - 20;
        const diag = h * 0.75 - (nx / Math.max(w, 1)) * (h * 0.52);
        const ny = diag + Math.sin(nx * 0.005 + time * 0.7 + n) * 42;
        ctx.beginPath();
        ctx.arc(nx, ny, n % 3 === 0 ? 2.1 : 1.4, 0, Math.PI * 2);
        ctx.fillStyle = n % 2 === 0 ? 'rgba(217, 255, 0, 0.65)' : 'rgba(255, 255, 255, 0.45)';
        ctx.fill();
      }

      if (!reducedMotion) {
        time += 0.012;
        rafId = window.requestAnimationFrame(draw);
      }
    };

    rafId = window.requestAnimationFrame(draw);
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
