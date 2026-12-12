/*
 * Glint AOD renderer — canvas 2D port of app/src/main/java/local/glint/PulseRenderer.java
 * Kept intentionally 1:1 with the Android implementation so the web demo matches the device.
 */
(function (global) {
  'use strict';

  const DEFAULT_ACCENT = '#EAF2FF';

  const S = {
    POND: 'pond',
    DUAL_DROP: 'dual_drop',
    SILK_ELLIPSE: 'silk_ellipse',
    ACOUSTIC_MIST: 'acoustic_mist',
    TOP_DROP: 'top_drop',
    SPRING_WAVE: 'spring_wave',
    EDGE_WHITE: 'edge_white',
    PERIMETER: 'perimeter',
    HORIZON: 'horizon',
    ZENITH_MOON: 'zenith_moon',
    TIGHT_HALO: 'tight_halo',
    HALO_RIPPLE: 'halo_ripple',
    LUNAR_VEIL: 'lunar_veil',
    CUTOUT_TWINS: 'cutout_twins',
    STAR_MOON_DUO: 'star_moon_duo',
    ZENITH_STAR: 'zenith_star'
  };

  const CATS = [
    { name: '涟漪', items: [
      { id: S.POND, name: '静水三环' },
      { id: S.DUAL_DROP, name: '雨落双涟' },
      { id: S.SILK_ELLIPSE, name: '纵屏丝绸波' },
      { id: S.ACOUSTIC_MIST, name: '柔雾声波晕' },
      { id: S.TOP_DROP, name: '顶孔坠滴波' },
      { id: S.SPRING_WAVE, name: '月泉涌波' }
    ]},
    { name: '柔光', items: [
      { id: S.EDGE_WHITE, name: '左右柔光' },
      { id: S.PERIMETER, name: 'R角流光' }
    ]},
    { name: '月晕', items: [
      { id: S.HORIZON, name: '底部月晕' },
      { id: S.ZENITH_MOON, name: '顶部月晕' },
      { id: S.TIGHT_HALO, name: '顶孔星环' },
      { id: S.HALO_RIPPLE, name: '星环微涟' },
      { id: S.LUNAR_VEIL, name: '月华倾瀑' },
      { id: S.CUTOUT_TWINS, name: '挖孔双涟' },
      { id: S.STAR_MOON_DUO, name: '星月同辉' },
      { id: S.ZENITH_STAR, name: '天光星环' }
    ]}
  ];

  // ---------------------------------------------------------------- helpers
  const clamp01 = v => (v < 0 ? 0 : v > 1 ? 1 : v);

  function pulseWidth(p) {
    p = clamp01(p);
    if (p < 0.3) {
      const d = (0.3 - p) / 0.3;
      return 1.0 - d * d * d;
    }
    const d = (p - 0.3) / 0.7;
    const s = 1.0 - d * d;
    return s * s;
  }

  function pulseBright(p) {
    p = clamp01(p);
    if (p < 0.3) {
      const d = (0.3 - p) / 0.3;
      return 1.0 - d * d * d * d;
    }
    const d = (p - 0.3) / 0.7;
    const s = 1.0 - d * d;
    return s * (1.0 - d * d * d);
  }

  function hexToRgb(hex) {
    const h = hex.replace('#', '');
    return [
      parseInt(h.slice(0, 2), 16),
      parseInt(h.slice(2, 4), 16),
      parseInt(h.slice(4, 6), 16)
    ];
  }

  function rgbToHex(r, g, b) {
    const c = v => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0');
    return '#' + c(r) + c(g) + c(b);
  }

  function mixColor(baseHex, accentHex, t) {
    t = Math.max(0, Math.min(1, t));
    const a = hexToRgb(baseHex), b = hexToRgb(accentHex);
    return rgbToHex(a[0] * (1 - t) + b[0] * t, a[1] * (1 - t) + b[1] * t, a[2] * (1 - t) + b[2] * t);
  }

  function withAlpha(hex, a) {
    a = clamp01(a);
    const c = hexToRgb(hex);
    return 'rgba(' + c[0] + ',' + c[1] + ',' + c[2] + ',' + a.toFixed(4) + ')';
  }

  function colorMix(mode) {
    if (mode === 'white') return 0;
    if (mode === 'vivid') return 0.85;
    return 0.35;
  }

  function metrics(w, h) {
    return {
      w: w,
      h: h,
      cornerR: w * (190 / 1220),
      camX: w * 0.5,
      camR: w * (33.5 / 1220),
      camY: h * (83 / 2656),
      cutoutBottom: h * (150 / 2656)
    };
  }

  function iconBaseSize(m) {
    return Math.max(16, m.w * 0.145);
  }

  function iconCenterY(m, pos, baseSize) {
    if (pos === 'cutout') return m.cutoutBottom + baseSize * 1.15;
    if (pos === 'center') return m.h * 0.50;
    return m.h * 0.39;
  }

  // ---------------------------------------------------------------- painter
  class Painter {
    constructor(ctx) {
      this.ctx = ctx;
    }

    // Radial gradient drawn as a filled circle: stops are fractions of `r`.
    radial(cx, cy, r, stops) {
      const g = this.ctx.createRadialGradient(cx, cy, 0, cx, cy, r);
      for (const s of stops) g.addColorStop(Math.max(0, Math.min(1, s[0])), s[1]);
      return g;
    }

    circle(cx, cy, r, style) {
      const ctx = this.ctx;
      ctx.beginPath();
      ctx.arc(cx, cy, Math.max(0.2, r), 0, Math.PI * 2);
      if (style) ctx.fillStyle = style;
      ctx.fill();
    }
  }

  function drawImpactBloom(P, cx, cy, pLocal, w, core, mid) {
    if (pLocal <= 0 || pLocal >= 1) return;
    const a = Math.sin(pLocal * Math.PI) * (1.0 - pLocal * 0.30);
    const r = w * (0.12 + 0.22 * pLocal);
    if (r <= 1 || a <= 0.004) return;
    P.circle(cx, cy, r, P.radial(cx, cy, r, [
      [0, withAlpha(core, 0.60 * a)],
      [0.45, withAlpha(mid, 0.26 * a)],
      [1, withAlpha(mid, 0)]
    ]));
  }

  function drawWaterRing(P, cx, cy, rad, band, energy, scaleY, core, mid, halo) {
    if (energy <= 0.004 || rad <= 1) return;
    const ctx = P.ctx;
    ctx.save();
    ctx.translate(cx, cy);
    if (scaleY !== 1) ctx.scale(1, scaleY);

    const innerR = Math.max(0.5, rad - band * 1.15);
    const outerR = rad + band * 0.34;
    const s0 = innerR / outerR;
    ctx.fillStyle = P.radial(0, 0, outerR, [
      [s0, withAlpha(halo, 0)],
      [s0 + (1 - s0) * 0.38, withAlpha(halo, 0.14 * energy)],
      [s0 + (1 - s0) * 0.68, withAlpha(mid, 0.36 * energy)],
      [s0 + (1 - s0) * 0.80, withAlpha(core, 0.72 * energy)],
      [s0 + (1 - s0) * 0.91, withAlpha(mid, 0.20 * energy)],
      [1, withAlpha(mid, 0)]
    ]);
    ctx.beginPath();
    ctx.arc(0, 0, outerR, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  }

  // ---------------------------------------------------------------- effects
  function drawPond(P, m, cx, cy, p, width, bright, core, mid, halo) {
    drawImpactBloom(P, cx, cy, p / 0.26, m.w, core, mid);
    const auraR = m.w * (0.48 + 0.16 * width);
    if (auraR > 1 && bright > 0.004) {
      P.circle(cx, cy, auraR, P.radial(cx, cy, auraR, [
        [0, withAlpha(mid, 0.25 * bright)],
        [0.45, withAlpha(halo, 0.09 * bright)],
        [1, withAlpha(halo, 0)]
      ]));
    }
    const waves = [
      [0.00, 0.78, 0.92, 1.00, 0.11],
      [0.13, 0.74, 0.76, 0.68, 0.085],
      [0.27, 0.68, 0.60, 0.42, 0.065]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.75);
      const rad = m.w * (0.11 + wv[2] * ease);
      const energy = Math.min(1, rp / 0.12) * Math.pow(1 - rp, 1.35) * wv[3];
      drawWaterRing(P, cx, cy, rad, m.w * (wv[4] * (0.75 + 0.55 * ease)),
        energy, 1, core, mid, halo);
    }
  }

  function drawDualDrop(P, m, cx, cy, p, bright, core, mid, halo) {
    drawImpactBloom(P, cx, cy, p / 0.20, m.w, core, mid);
    drawImpactBloom(P, cx, cy, (p - 0.34) / 0.22, m.w, core, mid);
    const beat2 = p > 0.34 ? Math.sin(Math.min(1, (p - 0.34) / 0.30) * Math.PI) * 0.25 : 0;
    const auraA = Math.min(1, bright + beat2 * (1 - p));
    const auraR = m.w * 0.56;
    if (auraA > 0.004) {
      P.circle(cx, cy, auraR, P.radial(cx, cy, auraR, [
        [0, withAlpha(mid, 0.24 * auraA)],
        [0.50, withAlpha(halo, 0.08 * auraA)],
        [1, withAlpha(halo, 0)]
      ]));
    }
    const waves = [
      [0.00, 0.62, 0.88, 0.96, 0.10],
      [0.10, 0.58, 0.68, 0.55, 0.075],
      [0.34, 0.62, 0.82, 0.78, 0.095],
      [0.45, 0.52, 0.58, 0.44, 0.070]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.6);
      const rad = m.w * (0.10 + wv[2] * ease);
      const energy = Math.min(1, rp / 0.11) * Math.pow(1 - rp, 1.30) * wv[3];
      drawWaterRing(P, cx, cy, rad, m.w * (wv[4] * (0.70 + 0.50 * ease)),
        energy, 1, core, mid, halo);
    }
  }

  function drawSilkEllipse(P, m, cx, cy, p, width, bright, core, mid, halo) {
    drawImpactBloom(P, cx, cy, p / 0.26, m.w, core, mid);
    const ctx = P.ctx;
    if (bright > 0.004) {
      ctx.save();
      ctx.translate(cx, cy);
      ctx.scale(1, 1.62);
      const auraR = m.w * 0.55;
      P.circle(0, 0, auraR, P.radial(0, 0, auraR, [
        [0, withAlpha(mid, 0.25 * bright)],
        [0.50, withAlpha(halo, 0.09 * bright)],
        [1, withAlpha(halo, 0)]
      ]));
      ctx.restore();
    }
    const waves = [
      [0.00, 0.82, 0.78, 0.98, 0.13],
      [0.15, 0.76, 0.64, 0.64, 0.10],
      [0.30, 0.68, 0.48, 0.38, 0.08]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.5);
      const rad = m.w * (0.10 + wv[2] * ease);
      const energy = Math.min(1, rp / 0.13) * Math.pow(1 - rp, 1.30) * wv[3];
      drawWaterRing(P, cx, cy, rad, m.w * (wv[4] * (0.75 + 0.55 * ease)),
        energy, 1.62, core, mid, halo);
    }
  }

  function drawAcousticMist(P, m, cx, cy, p, bright, core, mid, halo) {
    if (bright > 0.004) {
      const auraR = m.w * 0.65;
      P.circle(cx, cy, auraR, P.radial(cx, cy, auraR, [
        [0, withAlpha(core, 0.30 * bright)],
        [0.40, withAlpha(mid, 0.14 * bright)],
        [1, withAlpha(mid, 0)]
      ]));
    }
    const waves = [
      [0.00, 0.84, 0.86, 0.92, 0.22],
      [0.18, 0.76, 0.70, 0.65, 0.18],
      [0.36, 0.64, 0.54, 0.42, 0.15]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.2);
      const rad = m.w * (0.10 + wv[2] * ease);
      const energy = Math.sin(Math.min(1, rp) * Math.PI) * Math.pow(1 - rp, 0.6) * wv[3];
      if (energy <= 0.004) continue;
      const halfT = m.w * (wv[4] * (0.65 + 0.55 * ease));
      const innerR = Math.max(0.5, rad - halfT);
      const outerR = rad + halfT;
      const s0 = innerR / outerR;
      P.circle(cx, cy, outerR, P.radial(cx, cy, outerR, [
        [s0, withAlpha(halo, 0)],
        [s0 + (1 - s0) * 0.35, withAlpha(halo, 0.22 * energy)],
        [s0 + (1 - s0) * 0.52, withAlpha(core, 0.54 * energy)],
        [s0 + (1 - s0) * 0.72, withAlpha(mid, 0.18 * energy)],
        [1, withAlpha(mid, 0)]
      ]));
    }
  }

  function drawTopDrop(P, m, cx, cy, p, core, mid, halo) {
    const ctx = P.ctx;
    const dropEnd = 0.14;
    if (p < dropEnd) {
      const dp = p / dropEnd;
      const yEase = dp * dp * (1.25 - 0.25 * dp);
      const startY = m.camY + m.camR + 2;
      const dy = startY + (cy - startY) * Math.min(1, yEase);
      const dropA = Math.sin(Math.min(1, dp * 1.15) * Math.PI * 0.85);

      const originR = m.w * 0.14;
      P.circle(m.camX, startY, originR, P.radial(m.camX, startY, originR, [
        [0, withAlpha(core, 0.55 * (1 - dp))],
        [1, withAlpha(core, 0)]
      ]));

      const trailLen = m.w * (0.11 + 0.16 * dp);
      const trailTop = Math.max(startY, dy - trailLen);
      if (dy > trailTop + 1) {
        const g = ctx.createLinearGradient(cx, trailTop, cx, dy);
        g.addColorStop(0, withAlpha(mid, 0));
        g.addColorStop(0.70, withAlpha(mid, 0.35 * dropA));
        g.addColorStop(1, withAlpha(core, 0.92 * dropA));
        ctx.save();
        ctx.strokeStyle = g;
        ctx.lineWidth = Math.max(2, m.w * 0.012);
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(cx, trailTop);
        ctx.lineTo(cx, dy);
        ctx.stroke();
        ctx.restore();
      }

      const headR = Math.max(6, m.w * 0.055);
      P.circle(cx, dy, headR, P.radial(cx, dy, headR, [
        [0, withAlpha(core, 0.98 * dropA)],
        [0.40, withAlpha(mid, 0.45 * dropA)],
        [1, withAlpha(mid, 0)]
      ]));
    } else {
      const rpAll = (p - dropEnd) / (1 - dropEnd);
      drawPond(P, m, cx, cy, rpAll, pulseWidth(rpAll), pulseBright(rpAll), core, mid, halo);
    }
  }

  function drawTightHalo(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const unit = Math.max(1, m.w / 166);
    const ringR = m.camR + unit * (1.35 + 0.55 * width);
    const bloomR = m.camR + m.w * (0.11 + 0.08 * width);
    const b0 = Math.min(0.85, (m.camR * 0.92) / bloomR);

    P.circle(m.camX, m.camY, bloomR, P.radial(m.camX, m.camY, bloomR, [
      [b0, withAlpha(core, 0.72 * bright)],
      [Math.min(0.90, b0 + 0.22), withAlpha(mid, 0.36 * bright)],
      [Math.min(0.95, b0 + 0.52), withAlpha(halo, 0.11 * bright)],
      [1, withAlpha(halo, 0)]
    ]));

    ctx.fillStyle = 'none';
    ctx.beginPath();
    ctx.arc(m.camX, m.camY, ringR, 0, Math.PI * 2);
    ctx.strokeStyle = withAlpha(mid, 0.42 * bright);
    ctx.lineWidth = unit * (3.4 + 1.2 * width);
    ctx.stroke();

    ctx.strokeStyle = withAlpha(core, 0.98 * bright);
    ctx.lineWidth = unit * (1.45 + 0.45 * width);
    ctx.stroke();
  }

  function sampleHalfPerimeter(w, h, r, pad, t, side, out) {
    const x0 = pad, y0 = pad, rw = w - pad * 2, rh = h - pad * 2;
    const rad = Math.max(4, r - pad);
    const topHalf = rw * 0.5 - rad;
    const arc = Math.PI * 0.5 * rad;
    const sideLen = rh - 2 * rad;
    const total = topHalf + arc + sideLen + arc + topHalf;
    let d = clamp01(t) * total;
    const cx = w * 0.5;

    if (d <= topHalf) { out[0] = cx + side * d; out[1] = y0; return; }
    d -= topHalf;
    if (d <= arc) {
      const a = -Math.PI * 0.5 + (d / arc) * (Math.PI * 0.5);
      const ccx = side > 0 ? (x0 + rw - rad) : (x0 + rad);
      out[0] = ccx + side * Math.cos(a) * rad;
      out[1] = y0 + rad + Math.sin(a) * rad;
      return;
    }
    d -= arc;
    if (d <= sideLen) { out[0] = side > 0 ? (x0 + rw) : x0; out[1] = y0 + rad + d; return; }
    d -= sideLen;
    if (d <= arc) {
      const a = (d / arc) * (Math.PI * 0.5);
      const ccx = side > 0 ? (x0 + rw - rad) : (x0 + rad);
      out[0] = ccx + side * Math.cos(a) * rad;
      out[1] = y0 + rh - rad + Math.sin(a) * rad;
      return;
    }
    d -= arc;
    out[0] = (side > 0 ? (x0 + rw - rad) : (x0 + rad)) - side * d;
    out[1] = y0 + rh;
  }

  function drawPerimeter(P, m, p, bright, core, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const unit = Math.max(1, m.w / 166);
    const pad = unit * 1.6;
    const rr = Math.max(4, m.cornerR - pad);

    ctx.save();
    ctx.beginPath();
    ctx.roundRect(pad, pad, m.w - pad * 2, m.h - pad * 2, rr);
    ctx.strokeStyle = withAlpha(halo, 0.16 * bright);
    ctx.lineWidth = unit * 1.2;
    ctx.stroke();
    ctx.restore();

    const head = Math.min(1, p * 1.25);
    const tailLen = 0.42;
    const steps = 42;
    const p0 = [0, 0], p1 = [0, 0];
    ctx.lineCap = 'round';
    for (let side = -1; side <= 1; side += 2) {
      for (let i = 0; i < steps; i++) {
        const frac = i / steps;
        const tPos = head - (1 - frac) * tailLen;
        const tNext = tPos + tailLen / steps;
        if (tNext < 0 || tPos > 1) continue;
        sampleHalfPerimeter(m.w, m.h, m.cornerR, pad, Math.max(0, tPos), side, p0);
        sampleHalfPerimeter(m.w, m.h, m.cornerR, pad, Math.min(1, tNext), side, p1);
        const segAlpha = Math.pow(frac, 1.8) * bright;

        ctx.beginPath();
        ctx.moveTo(p0[0], p0[1]);
        ctx.lineTo(p1[0], p1[1]);
        ctx.strokeStyle = withAlpha(halo, 0.30 * segAlpha);
        ctx.lineWidth = unit * 7.0;
        ctx.stroke();

        ctx.beginPath();
        ctx.moveTo(p0[0], p0[1]);
        ctx.lineTo(p1[0], p1[1]);
        ctx.strokeStyle = withAlpha(core, 0.96 * segAlpha);
        ctx.lineWidth = unit * 1.75;
        ctx.stroke();
      }
    }
  }

  function drawEdgeGlow(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const spread = m.w * (0.08 + 0.30 * width);
    const topInset = m.h * (0.10 * (1 - width));
    const bandR = Math.max(1, (m.h - topInset * 2) * 0.48);
    for (let side = -1; side <= 1; side += 2) {
      ctx.save();
      ctx.translate(side < 0 ? 0 : m.w, m.h * 0.5);
      ctx.scale(spread / bandR, 1);
      P.circle(0, 0, bandR, P.radial(0, 0, bandR, [
        [0, withAlpha(core, 0.96 * bright)],
        [0.30, withAlpha(mid, 0.50 * bright)],
        [0.66, withAlpha(halo, 0.14 * bright)],
        [1, withAlpha(halo, 0)]
      ]));
      ctx.restore();
    }
  }

  function drawHorizon(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const riseY = m.h + m.h * (0.14 - 0.18 * width);
    const radX = m.w * (0.72 + 0.18 * width);
    const radY = Math.max(1, m.h * (0.28 + 0.12 * width));
    ctx.save();
    ctx.translate(m.w * 0.5, riseY);
    ctx.scale(radX / radY, 1);
    P.circle(0, 0, radY, P.radial(0, 0, radY, [
      [0, withAlpha(core, 0.96 * bright)],
      [0.32, withAlpha(mid, 0.48 * bright)],
      [0.68, withAlpha(halo, 0.14 * bright)],
      [1, withAlpha(halo, 0)]
    ]));
    ctx.restore();

    const unit = Math.max(1, m.w / 166);
    const g = ctx.createLinearGradient(m.w * 0.15, m.h, m.w * 0.85, m.h);
    g.addColorStop(0, withAlpha(core, 0));
    g.addColorStop(0.5, withAlpha(core, 0.88 * bright));
    g.addColorStop(1, withAlpha(core, 0));
    ctx.beginPath();
    ctx.moveTo(m.w * 0.16, m.h - unit * 1.8);
    ctx.lineTo(m.w * 0.84, m.h - unit * 1.8);
    ctx.strokeStyle = g;
    ctx.lineWidth = unit * 2.2;
    ctx.stroke();
  }

  function drawZenithMoon(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const dropY = -m.h * (0.13 - 0.17 * width);
    const radX = m.w * (0.74 + 0.18 * width);
    const radY = Math.max(1, m.h * (0.27 + 0.13 * width));
    ctx.save();
    ctx.translate(m.w * 0.5, dropY);
    ctx.scale(radX / radY, 1);
    P.circle(0, 0, radY, P.radial(0, 0, radY, [
      [0, withAlpha(core, 0.94 * bright)],
      [0.32, withAlpha(mid, 0.46 * bright)],
      [0.68, withAlpha(halo, 0.13 * bright)],
      [1, withAlpha(halo, 0)]
    ]));
    ctx.restore();

    const unit = Math.max(1, m.w / 166);
    const g = ctx.createLinearGradient(m.w * 0.15, 0, m.w * 0.85, 0);
    g.addColorStop(0, withAlpha(core, 0));
    g.addColorStop(0.5, withAlpha(core, 0.85 * bright));
    g.addColorStop(1, withAlpha(core, 0));
    ctx.beginPath();
    ctx.moveTo(m.w * 0.16, unit * 1.8);
    ctx.lineTo(m.w * 0.84, unit * 1.8);
    ctx.strokeStyle = g;
    ctx.lineWidth = unit * 2.2;
    ctx.stroke();
  }

  function drawCutoutRim(P, m, width, bright, core, mid) {
    const ctx = P.ctx;
    const unit = Math.max(1, m.w / 166);
    const ringR = m.camR + unit * (1.35 + 0.50 * width);
    ctx.beginPath();
    ctx.arc(m.camX, m.camY, ringR, 0, Math.PI * 2);
    ctx.strokeStyle = withAlpha(mid, 0.42 * bright);
    ctx.lineWidth = unit * (3.2 + 1.0 * width);
    ctx.stroke();

    ctx.strokeStyle = withAlpha(core, 0.98 * bright);
    ctx.lineWidth = unit * (1.45 + 0.40 * width);
    ctx.stroke();
    return ringR;
  }

  function drawSpringWave(P, m, p, bright, core, mid, halo) {
    const ox = m.w * 0.5, oy = m.h + 2;
    const baseR = m.w * 0.75;
    if (bright > 0.004) {
      P.circle(ox, oy, baseR, P.radial(ox, oy, baseR, [
        [0, withAlpha(core, 0.65 * bright)],
        [0.45, withAlpha(mid, 0.22 * bright)],
        [1, withAlpha(mid, 0)]
      ]));
    }
    const waves = [
      [0.00, 0.84, 0.56, 0.96, 0.16],
      [0.16, 0.76, 0.46, 0.66, 0.13],
      [0.32, 0.66, 0.35, 0.42, 0.10]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.5);
      const rad = m.w * 0.12 + m.h * (wv[2] * ease);
      const energy = Math.min(1, rp / 0.12) * Math.pow(1 - rp, 1.3) * wv[3];
      drawWaterRing(P, ox, oy, rad, m.w * (wv[4] * (0.7 + 0.5 * ease)),
        energy, 1, core, mid, halo);
    }
  }

  function drawHaloRipple(P, m, p, width, bright, core, mid, halo) {
    if (bright > 0.004) {
      const bloomR = m.camR + m.w * (0.10 + 0.08 * width);
      const b0 = Math.min(0.85, (m.camR * 0.9) / bloomR);
      P.circle(m.camX, m.camY, bloomR, P.radial(m.camX, m.camY, bloomR, [
        [b0, withAlpha(core, 0.72 * bright)],
        [Math.min(0.90, b0 + 0.24), withAlpha(mid, 0.34 * bright)],
        [Math.min(0.95, b0 + 0.55), withAlpha(halo, 0.10 * bright)],
        [1, withAlpha(halo, 0)]
      ]));
    }
    const ringR = drawCutoutRim(P, m, width, bright, core, mid);
    const rp = (p - 0.10) / 0.82;
    if (rp > 0 && rp < 1) {
      const ease = 1 - Math.pow(1 - rp, 2.6);
      const rad = ringR + m.w * (0.44 * ease);
      const energy = Math.min(1, rp / 0.14) * Math.pow(1 - rp, 1.4) * 0.76;
      drawWaterRing(P, m.camX, m.camY, rad, m.w * 0.095, energy, 1, core, mid, halo);
    }
  }

  function drawLunarVeil(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const reachY = m.h * (0.18 + 0.30 * width);
    const spreadX = m.w * (0.36 + 0.24 * width);
    const ry = Math.max(1, reachY * 0.72);
    ctx.save();
    ctx.translate(m.camX, m.camY + reachY * 0.32);
    ctx.scale(spreadX / ry, 1);
    P.circle(0, 0, ry, P.radial(0, -reachY * 0.22, ry, [
      [0, withAlpha(core, 0.64 * bright)],
      [0.32, withAlpha(mid, 0.30 * bright)],
      [0.68, withAlpha(halo, 0.09 * bright)],
      [1, withAlpha(halo, 0)]
    ]));
    ctx.restore();
    drawCutoutRim(P, m, width, bright, core, mid);
  }

  function drawCutoutTwins(P, m, p, width, bright, core, mid, halo) {
    if (bright > 0.004) {
      const bloomR = m.camR + m.w * (0.10 + 0.08 * width);
      const b0 = Math.min(0.85, (m.camR * 0.9) / bloomR);
      P.circle(m.camX, m.camY, bloomR, P.radial(m.camX, m.camY, bloomR, [
        [b0, withAlpha(core, 0.72 * bright)],
        [Math.min(0.92, b0 + 0.28), withAlpha(mid, 0.32 * bright)],
        [1, withAlpha(mid, 0)]
      ]));
    }
    const ringR = drawCutoutRim(P, m, width, bright, core, mid);
    const waves = [
      [0.06, 0.78, 0.56, 0.80, 0.095],
      [0.22, 0.70, 0.42, 0.52, 0.075]
    ];
    for (const wv of waves) {
      const rp = (p - wv[0]) / wv[1];
      if (rp <= 0 || rp >= 1) continue;
      const ease = 1 - Math.pow(1 - rp, 2.6);
      const rad = ringR + m.w * (wv[2] * ease);
      const energy = Math.min(1, rp / 0.14) * Math.pow(1 - rp, 1.4) * wv[3];
      drawWaterRing(P, m.camX, m.camY, rad, m.w * (wv[4] * (0.75 + 0.45 * ease)),
        energy, 1, core, mid, halo);
    }
  }

  function drawStarMoonDuo(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    const ctx = P.ctx;
    const bloomR = m.camR + m.w * (0.12 + 0.08 * width);
    const b0 = Math.min(0.85, (m.camR * 0.9) / bloomR);
    P.circle(m.camX, m.camY, bloomR, P.radial(m.camX, m.camY, bloomR, [
      [b0, withAlpha(core, 0.76 * bright)],
      [Math.min(0.92, b0 + 0.28), withAlpha(mid, 0.34 * bright)],
      [1, withAlpha(mid, 0)]
    ]));
    drawCutoutRim(P, m, width, bright, core, mid);

    const riseY = m.h + m.h * (0.16 - 0.16 * width);
    const radX = m.w * (0.64 + 0.16 * width);
    const radY = Math.max(1, m.h * (0.22 + 0.10 * width));
    ctx.save();
    ctx.translate(m.w * 0.5, riseY);
    ctx.scale(radX / radY, 1);
    P.circle(0, 0, radY, P.radial(0, 0, radY, [
      [0, withAlpha(core, 0.88 * bright)],
      [0.34, withAlpha(mid, 0.42 * bright)],
      [0.70, withAlpha(halo, 0.11 * bright)],
      [1, withAlpha(halo, 0)]
    ]));
    ctx.restore();

    const unit = Math.max(1, m.w / 166);
    const g = ctx.createLinearGradient(m.w * 0.20, m.h, m.w * 0.80, m.h);
    g.addColorStop(0, withAlpha(core, 0));
    g.addColorStop(0.5, withAlpha(core, 0.78 * bright));
    g.addColorStop(1, withAlpha(core, 0));
    ctx.beginPath();
    ctx.moveTo(m.w * 0.22, m.h - unit * 1.8);
    ctx.lineTo(m.w * 0.78, m.h - unit * 1.8);
    ctx.strokeStyle = g;
    ctx.lineWidth = unit * 1.9;
    ctx.stroke();
  }

  /**
   * 天光星环 — 顶部月华新月自上方沉入 + 顶孔紧贴星环与微光冕。
   */
  function drawZenithStar(P, m, width, bright, core, mid, halo) {
    if (bright <= 0.004) return;
    drawZenithMoon(P, m, width * 0.92, bright * 0.86, core, mid, halo);

    const bloomR = m.camR + m.w * (0.11 + 0.07 * width);
    const b0 = Math.min(0.85, (m.camR * 0.9) / bloomR);
    P.circle(m.camX, m.camY, bloomR, P.radial(m.camX, m.camY, bloomR, [
      [b0, withAlpha(core, 0.78 * bright)],
      [Math.min(0.92, b0 + 0.28), withAlpha(mid, 0.32 * bright)],
      [1, withAlpha(mid, 0)]
    ]));
    drawCutoutRim(P, m, width, bright, core, mid);
  }

  // ---------------------------------------------------------------- icons
  const GLYPHS = {
    chat: (ctx, s) => {
      ctx.beginPath();
      ctx.moveTo(-0.30 * s, -0.24 * s);
      ctx.lineTo(0.30 * s, -0.24 * s);
      ctx.quadraticCurveTo(0.40 * s, -0.24 * s, 0.40 * s, -0.12 * s);
      ctx.lineTo(0.40 * s, 0.10 * s);
      ctx.quadraticCurveTo(0.40 * s, 0.22 * s, 0.28 * s, 0.22 * s);
      ctx.lineTo(-0.06 * s, 0.22 * s);
      ctx.lineTo(-0.24 * s, 0.36 * s);
      ctx.lineTo(-0.24 * s, 0.22 * s);
      ctx.quadraticCurveTo(-0.38 * s, 0.22 * s, -0.38 * s, 0.10 * s);
      ctx.lineTo(-0.38 * s, -0.12 * s);
      ctx.quadraticCurveTo(-0.38 * s, -0.24 * s, -0.30 * s, -0.24 * s);
      ctx.fill();
    },
    mail: (ctx, s) => {
      ctx.beginPath();
      ctx.roundRect(-0.34 * s, -0.22 * s, 0.68 * s, 0.44 * s, 0.08 * s);
      ctx.fill();
      ctx.save();
      ctx.globalCompositeOperation = 'destination-out';
      ctx.lineWidth = 0.055 * s;
      ctx.strokeStyle = '#000';
      ctx.beginPath();
      ctx.moveTo(-0.30 * s, -0.14 * s);
      ctx.lineTo(0, 0.06 * s);
      ctx.lineTo(0.30 * s, -0.14 * s);
      ctx.stroke();
      ctx.restore();
    },
    music: (ctx, s) => {
      ctx.beginPath();
      ctx.ellipse(-0.12 * s, 0.24 * s, 0.14 * s, 0.11 * s, -0.35, 0, Math.PI * 2);
      ctx.fill();
      ctx.beginPath();
      ctx.ellipse(0.24 * s, 0.16 * s, 0.14 * s, 0.11 * s, -0.35, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillRect(-0.01 * s, -0.30 * s, 0.05 * s, 0.54 * s);
      ctx.fillRect(0.30 * s, -0.36 * s, 0.05 * s, 0.52 * s);
      ctx.beginPath();
      ctx.moveTo(-0.01 * s, -0.30 * s);
      ctx.lineTo(0.35 * s, -0.36 * s);
      ctx.lineTo(0.35 * s, -0.24 * s);
      ctx.lineTo(-0.01 * s, -0.18 * s);
      ctx.fill();
    },
    camera: (ctx, s) => {
      ctx.beginPath();
      ctx.roundRect(-0.34 * s, -0.20 * s, 0.68 * s, 0.42 * s, 0.09 * s);
      ctx.fill();
      ctx.save();
      ctx.globalCompositeOperation = 'destination-out';
      ctx.beginPath();
      ctx.arc(0, 0.02 * s, 0.12 * s, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }
  };

  function drawIconBody(P, x, y, size, alpha, spec) {
    const ctx = P.ctx;
    const half = size * 0.5;
    const corner = size * 0.24;
    ctx.save();
    ctx.globalAlpha = clamp01(alpha);
    const g = ctx.createLinearGradient(x - half, y - half, x + half, y + half);
    g.addColorStop(0, spec.a);
    g.addColorStop(1, spec.b);
    ctx.fillStyle = g;
    ctx.beginPath();
    ctx.roundRect(x - half, y - half, size, size, corner);
    ctx.fill();
    ctx.save();
    ctx.translate(x, y);
    ctx.fillStyle = 'rgba(255,255,255,0.94)';
    (GLYPHS[spec.glyph] || GLYPHS.chat)(ctx, size);
    ctx.restore();
    ctx.restore();
  }

  function drawSingleIcon(P, m, spec, cx, cy, size, alphaFactor, style, p, secondary) {
    if (!spec || alphaFactor <= 0.005) return;
    const ctx = P.ctx;
    const accent = spec.a;
    let scale = 1, offsetY = 0;
    if (!secondary && (style === 'crystal' || style === 'chroma_breathe')) {
      const lift = p < 0.3
        ? (1 - Math.pow(1 - p / 0.3, 3))
        : (1 - 0.32 * ((p - 0.3) / 0.7));
      scale = 0.85 + 0.15 * lift;
      offsetY = (1 - lift) * size * 0.25;
    }

    const drawY = cy + offsetY;
    const s = size * scale;
    const half = s * 0.5;
    const corner = s * 0.24;

    if (!secondary) {
      if (style === 'crystal') {
        const glowR = s * 1.45;
        P.circle(cx, drawY, glowR, P.radial(cx, drawY, glowR, [
          [0.12, withAlpha(accent, 0.42 * alphaFactor)],
          [0.55, withAlpha(accent, 0.13 * alphaFactor)],
          [1, withAlpha(accent, 0)]
        ]));
      } else if (style === 'chroma_breathe') {
        const sat = Math.pow(clamp01(alphaFactor), 1.5);
        const haloC = mixColor('#EBF0F8', accent, sat);
        const glowR = s * 1.32;
        P.circle(cx, drawY, glowR, P.radial(cx, drawY, glowR, [
          [0.12, withAlpha(haloC, 0.32 * alphaFactor)],
          [1, withAlpha(haloC, 0)]
        ]));
      } else if (style === 'monochrome') {
        const glowR = s * 1.25;
        P.circle(cx, drawY, glowR, P.radial(cx, drawY, glowR, [
          [0.10, withAlpha('#FFFFFF', 0.24 * alphaFactor)],
          [1, withAlpha('#FFFFFF', 0)]
        ]));
      }
    }

    ctx.save();
    if (style === 'monochrome') {
      ctx.fillStyle = withAlpha('#FFFFFF', 0.09 * alphaFactor);
      ctx.beginPath();
      ctx.roundRect(cx - half, drawY - half, s, s, corner);
      ctx.fill();
    }

    // clip to the rounded square, then paint the glyph art inside
    ctx.beginPath();
    ctx.roundRect(cx - half, drawY - half, s, s, corner);
    ctx.clip();

    if (style === 'monochrome') {
      drawIconBody(P, cx, drawY, s, 1, {
        a: withAlpha('#FFFFFF', alphaFactor), b: withAlpha('#FFFFFF', alphaFactor), glyph: spec.glyph
      });
      ctx.globalCompositeOperation = 'source-atop';
      ctx.fillStyle = withAlpha('#FFFFFF', 1);
    } else if (style === 'chroma_breathe') {
      drawIconBody(P, cx, drawY, s, Math.pow(clamp01(alphaFactor), 1.8) * 0.9 + 0.1, spec);
    } else {
      drawIconBody(P, cx, drawY, s, 1, spec);
    }
    ctx.restore();

    if (style === 'crystal' || style === 'chroma_breathe') {
      const strokeW = Math.max(1, s * 0.032);
      const g = ctx.createLinearGradient(cx - half, drawY - half, cx + half, drawY + half);
      g.addColorStop(0, withAlpha('#FFFFFF', 0.70 * alphaFactor));
      g.addColorStop(0.5, withAlpha('#FFFFFF', 0.12 * alphaFactor));
      g.addColorStop(1, withAlpha('#FFFFFF', 0.32 * alphaFactor));
      ctx.beginPath();
      ctx.roundRect(cx - half + strokeW * 0.5, drawY - half + strokeW * 0.5,
        s - strokeW, s - strokeW, corner);
      ctx.strokeStyle = g;
      ctx.lineWidth = strokeW;
      ctx.stroke();
    } else if (style === 'monochrome') {
      const strokeW = Math.max(1, s * 0.036);
      ctx.beginPath();
      ctx.roundRect(cx - half + strokeW * 0.5, drawY - half + strokeW * 0.5,
        s - strokeW, s - strokeW, corner);
      ctx.strokeStyle = withAlpha('#FFFFFF', 0.44 * alphaFactor);
      ctx.lineWidth = strokeW;
      ctx.stroke();
    }
  }

  function drawOverflowPill(P, m, cx, cy, size, overflow, alpha) {
    const ctx = P.ctx;
    const half = size * 0.5;
    const corner = size * 0.28;
    ctx.beginPath();
    ctx.roundRect(cx - half, cy - half, size, size, corner);
    ctx.fillStyle = withAlpha('#FFFFFF', 0.14 * alpha);
    ctx.fill();
    ctx.strokeStyle = withAlpha('#FFFFFF', 0.38 * alpha);
    ctx.lineWidth = Math.max(1, size * 0.045);
    ctx.stroke();

    ctx.save();
    ctx.fillStyle = withAlpha('#FFFFFF', 0.92 * alpha);
    ctx.font = '700 ' + Math.max(10, size * 0.44).toFixed(1) + 'px "PingFang SC", sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText('+' + overflow, cx, cy + size * 0.02);
    ctx.restore();
  }

  function drawIconCluster(P, m, icons, multi, iconStyle, lightStyle, iconPos, p) {
    if (!icons || !icons.length) return;
    if (!(P instanceof Painter)) P = new Painter(P);
    p = clamp01(p);
    let iconP = p;
    let alphaFactor;
    if (lightStyle === S.TOP_DROP) {
      if (p < 0.14) return;
      iconP = (p - 0.14) / 0.86;
      alphaFactor = pulseBright(iconP);
    } else if (lightStyle === S.DUAL_DROP) {
      const beat2 = p > 0.34 ? Math.sin(Math.min(1, (p - 0.34) / 0.30) * Math.PI) * 0.25 : 0;
      alphaFactor = Math.min(1, pulseBright(p) + beat2 * (1 - p));
    } else {
      alphaFactor = pulseBright(p);
    }
    if (alphaFactor <= 0.005) return;

    const totalCount = multi ? icons.length : 1;
    const baseSize = iconBaseSize(m);
    const cx = m.w * 0.5;
    const cy = iconCenterY(m, iconPos, baseSize);
    const primaryScale = totalCount === 1 ? 1.0 : 0.96;
    const primaryY = totalCount === 1 ? cy : cy - baseSize * 0.14;
    const style = iconStyle || 'crystal';

    drawSingleIcon(P, m, icons[0], cx, primaryY, baseSize * primaryScale, alphaFactor, style, iconP, false);
    if (totalCount <= 1) return;

    const secondaryTotal = totalCount - 1;
    const overflow = secondaryTotal > 4 ? (secondaryTotal - 3) : 0;
    const visibleIcons = overflow > 0 ? 3 : secondaryTotal;
    const slotCount = visibleIcons + (overflow > 0 ? 1 : 0);

    const sizeTable = [0, 0.50, 0.47, 0.44, 0.41];
    const gapTable = [0, 0, 0.42, 0.34, 0.26];
    const miniS = baseSize * sizeTable[slotCount];
    const gap = miniS * gapTable[slotCount];
    const rowW = slotCount * miniS + (slotCount - 1) * gap;
    const startX = cx - rowW * 0.5 + miniS * 0.5;
    const baseRowY = primaryY + baseSize * 0.92;

    for (let i = 0; i < slotCount; i++) {
      const delay = 0.05 + i * 0.035;
      const enter = iconP < delay ? 0 : Math.min(1, (iconP - delay) / 0.18);
      const ease = 1 - Math.pow(1 - enter, 3);
      const slotAlpha = alphaFactor * 0.62 * ease;
      if (slotAlpha <= 0.005) continue;

      const mx = startX + i * (miniS + gap);
      const normPos = slotCount > 1 ? ((i / (slotCount - 1)) * 2 - 1) : 0;
      const arcDrop = slotCount >= 3 ? (normPos * normPos * miniS * 0.16) : 0;
      const my = baseRowY + arcDrop + (1 - ease) * miniS * 0.35;

      if (overflow > 0 && i === slotCount - 1) {
        drawOverflowPill(P, m, mx, my, miniS, overflow, slotAlpha / 0.62);
      } else {
        drawSingleIcon(P, m, icons[i + 1], mx, my, miniS, slotAlpha, style, iconP, true);
      }
    }
  }

  // ---------------------------------------------------------------- entry
  function render(ctx, m, opts) {
    const p = clamp01(opts.p);
    const mix = colorMix(opts.colorMode);
    const core = mixColor('#FFFFFF', opts.accent, mix * 0.36);
    const mid = mixColor('#FFFFFF', opts.accent, mix * 0.85);
    const halo = mixColor('#E1EAFA', opts.accent, Math.min(1, mix * 1.15));

    const width = pulseWidth(p);
    const bright = pulseBright(p);
    const baseSize = iconBaseSize(m);
    const iconCx = m.w * 0.5;
    const iconCy = iconCenterY(m, opts.iconPos, baseSize);
    const P = new Painter(ctx);
    const style = opts.style;

    switch (style) {
      case S.DUAL_DROP: drawDualDrop(P, m, iconCx, iconCy, p, bright, core, mid, halo); break;
      case S.SILK_ELLIPSE: drawSilkEllipse(P, m, iconCx, iconCy, p, width, bright, core, mid, halo); break;
      case S.ACOUSTIC_MIST: drawAcousticMist(P, m, iconCx, iconCy, p, bright, core, mid, halo); break;
      case S.TOP_DROP: drawTopDrop(P, m, iconCx, iconCy, p, core, mid, halo); break;
      case S.SPRING_WAVE: drawSpringWave(P, m, p, bright, core, mid, halo); break;
      case S.PERIMETER: drawPerimeter(P, m, p, bright, core, halo); break;
      case S.EDGE_WHITE: drawEdgeGlow(P, m, width, bright, core, mid, halo); break;
      case S.TIGHT_HALO: drawTightHalo(P, m, width, bright, core, mid, halo); break;
      case S.HORIZON: drawHorizon(P, m, width, bright, core, mid, halo); break;
      case S.ZENITH_MOON: drawZenithMoon(P, m, width, bright, core, mid, halo); break;
      case S.HALO_RIPPLE: drawHaloRipple(P, m, p, width, bright, core, mid, halo); break;
      case S.LUNAR_VEIL: drawLunarVeil(P, m, width, bright, core, mid, halo); break;
      case S.CUTOUT_TWINS: drawCutoutTwins(P, m, p, width, bright, core, mid, halo); break;
      case S.STAR_MOON_DUO: drawStarMoonDuo(P, m, width, bright, core, mid, halo); break;
      case S.ZENITH_STAR: drawZenithStar(P, m, width, bright, core, mid, halo); break;
      default: drawPond(P, m, iconCx, iconCy, p, width, bright, core, mid, halo);
    }
  }

  global.Glint = {
    S, CATS, DEFAULT_ACCENT,
    metrics, iconBaseSize, iconCenterY, pulseWidth, pulseBright,
    mixColor, withAlpha, render, drawIconCluster,
    Painter
  };
})(typeof window !== 'undefined' ? window : globalThis);
