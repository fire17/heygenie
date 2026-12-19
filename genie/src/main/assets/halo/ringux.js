/* halo/ring/src/ringux.js — THE PURE CORE of the vitals ring's UX half (lane -43, H2-APIUX).
 *
 * No DOM, no fetch, no timers. Runs identically in node (the headless tests) and inside the halo
 * element (concatenated ahead of ringdom.js by build.js). Everything here is a total function of
 * its arguments, so every rule below is provable without the overlay running.
 *
 * WHAT IT OWNS (his spec, LEDGER -43 / hands canon 110-112, via the MIND):
 *   · colour resolution — base -> severity -> RED gradient, manual override, RAINBOW FADE CYCLE
 *   · ring GEOMETRY — radius and position are properties of the RING, never "element scale":
 *     growing the radius keeps the ring's CENTRE pinned and grows the host box around it
 *   · the hover TOOLTIP state machine — armed only past a red threshold, names WHICH metric and
 *     its numbers, and a small dismiss MUTES this incident until it worsens drastically
 *   · the visibility ledger the ring's right-click menu edits (show/hide all others, per-element
 *     toggles) — a pure list reducer, so the persisted file and the live overlay can never
 *     disagree about what a toggle MEANS
 *
 * THE ONE-LINE INVERTIBLE MAPPING (his requirement, so the ring can be read backwards):
 *   colour = base + (RED - base) * sev        per channel, sev in [0,1]
 *   sev    = (colour - base) / (RED - base)   on the channel with the widest base..RED spread
 * White base => full red at sev 1, and sevFromColor(sevColor(base, s)) === s to 3 decimals.
 *
 * SEVERITY, when nobody else supplies it (H1 owns the standing vitals process and may write
 * ring.vitals.sev directly; this is the fallback and the definition the tooltip text quotes):
 *   sev = max( pressureSev(level), (AVAIL_HI - availPct) / (AVAIL_HI - AVAIL_LO) )
 *   inverse: availPct = AVAIL_HI - sev * (AVAIL_HI - AVAIL_LO)      (30% -> 0, 5% -> 1)
 *   pressure levels are the kernel's own (bringup/mem-guard.sh): 1 normal, 2 warn, 4 critical.
 */
(function (root, factory) {
  var api = factory();
  if (typeof module === "object" && module.exports) module.exports = api;
  root.RingUX = api;
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  var RED = [255, 0, 0];

  var C = {
    THRESHOLD: 0.6,      // tooltip arms at/above this severity ("past a red threshold")
    REARM: 0.15,         // a muted incident reshows only after +0.15 severity ("worsens drastically")
    AVAIL_HI: 30,        // % memory available that means sev 0
    AVAIL_LO: 5,         // % memory available that means sev 1
    RAINBOW_MS: 6000,    // one full hue cycle
    RAINBOW_SAT: 85,
    RAINBOW_LIGHT: 62,
    GLOW_PAD: 22,        // px of blur/displacement halo painted outside the stroke (filter wavy2)
  };

  // ── colour ────────────────────────────────────────────────────────────────────────────────
  function clamp01(x) { return x < 0 ? 0 : x > 1 ? 1 : x; }
  function clamp(lo, hi, x) { return x < lo ? lo : x > hi ? hi : x; }

  var NAMED = { white: [255, 255, 255], black: [0, 0, 0], red: [255, 0, 0] };

  /** "#fff" | "#ffffff" | "rgb(r,g,b)" | white/black/red -> [r,g,b]; null when unparseable */
  function parseColor(c) {
    if (Array.isArray(c) && c.length === 3) return c.map(function (v) { return clamp(0, 255, Math.round(v)); });
    if (typeof c !== "string") return null;
    var s = c.trim().toLowerCase();
    if (NAMED[s]) return NAMED[s].slice();
    var m = s.match(/^#([0-9a-f]{3})$/);
    if (m) return [parseInt(m[1][0] + m[1][0], 16), parseInt(m[1][1] + m[1][1], 16), parseInt(m[1][2] + m[1][2], 16)];
    m = s.match(/^#([0-9a-f]{6})$/);
    if (m) return [parseInt(m[1].slice(0, 2), 16), parseInt(m[1].slice(2, 4), 16), parseInt(m[1].slice(4, 6), 16)];
    m = s.match(/^rgba?\(([^)]+)\)$/);
    if (m) {
      var p = m[1].split(",").map(function (v) { return parseFloat(v); });
      if (p.length >= 3 && p.slice(0, 3).every(function (v) { return !isNaN(v); })) return p.slice(0, 3).map(function (v) { return clamp(0, 255, Math.round(v)); });
    }
    return null;
  }

  function hex(rgb) {
    return "#" + rgb.map(function (v) { return clamp(0, 255, Math.round(v)).toString(16).padStart(2, "0"); }).join("");
  }

  /** base -> RED lerp. sev 0 = base exactly, sev 1 = pure red. */
  function sevColor(base, sev) {
    var b = parseColor(base) || [255, 255, 255];
    var s = clamp01(Number(sev) || 0);
    return hex([0, 1, 2].map(function (i) { return b[i] + (RED[i] - b[i]) * s; }));
  }

  /** the inverse — read a painted ring back to a severity (used by the tests and by verification) */
  function sevFromColor(base, color) {
    var b = parseColor(base) || [255, 255, 255];
    var c = parseColor(color);
    if (!c) return null;
    var i = 0, spread = 0;
    for (var k = 0; k < 3; k++) { var d = Math.abs(RED[k] - b[k]); if (d > spread) { spread = d; i = k; } }
    if (spread === 0) return null;                       // base IS red: nothing to read back
    return clamp01((c[i] - b[i]) / (RED[i] - b[i]));
  }

  /** RAINBOW FADE CYCLE — deterministic in elapsed ms, so a test can pin any frame */
  function rainbowColor(elapsedMs, cfg) {
    cfg = cfg || {};
    var period = Number(cfg.period_ms || cfg.period || C.RAINBOW_MS);
    if (!(period > 0)) period = C.RAINBOW_MS;
    var sat = cfg.sat === undefined ? C.RAINBOW_SAT : Number(cfg.sat);
    var light = cfg.light === undefined ? C.RAINBOW_LIGHT : Number(cfg.light);
    var e = Number(elapsedMs) || 0;
    var hue = ((e % period) / period) * 360;
    if (hue < 0) hue += 360;
    return "hsl(" + hue.toFixed(1) + ", " + sat + "%, " + light + "%)";
  }

  /** kernel pressure level (1 normal · 2 warn · 4 critical) -> severity */
  function pressureSev(level) {
    var l = Number(level);
    if (l >= 4) return 1;
    if (l >= 2) return 0.5;
    return 0;
  }

  /** the fallback severity definition (H1's daemon may supply sev itself; see header) */
  function sevFromVitals(v) {
    v = v || {};
    if (v.sev !== undefined && v.sev !== null && !isNaN(Number(v.sev))) return clamp01(Number(v.sev));
    var avail = v.availPct === undefined ? v.avail : v.availPct;
    var availSev = avail === undefined || avail === null || isNaN(Number(avail))
      ? 0 : clamp01((C.AVAIL_HI - Number(avail)) / (C.AVAIL_HI - C.AVAIL_LO));
    return clamp01(Math.max(pressureSev(v.level), availSev));
  }

  /** inverse of the availability leg — states what a painted severity CLAIMS about the machine */
  function availFromSev(sev) { return C.AVAIL_HI - clamp01(sev) * (C.AVAIL_HI - C.AVAIL_LO); }

  /**
   * THE PAINTER'S DECISION, as a function. One place resolves every colour input, so "who is
   * writing the ring right now" is always answerable (the result carries `mode` and `sev`).
   *   state = {base, mode:"vitals"|"manual"|"rainbow", manual, rainbow, vitals, t0}
   */
  /**
   * THE TWO SPELLINGS, reconciled. H1's controller (halo/ring-controller.js) and its daemon
   * (bringup/ring-vitals.py) landed on the same contract with a few different words for the same
   * things — and its own rule is "whoever paints, paints alone; when window.__ringux is up, it
   * owns the stroke". So this painter must understand BOTH spellings, or a `lm-ring`-style write
   * from either half would silently do nothing:
   *     mode "solid"    == mode "manual"          ring.color     -> ring.manual
   *     ring.gradient   -> a manual {from,to}     ring.rainbow_ms-> ring.rainbow.period_ms
   *     ring.severity   -> ring.vitals.sev        (the daemon writes both; either alone is enough)
   * Total and pure, so the reconciliation is a test, not a hope.
   */
  function normalizeState(raw) {
    var s = raw || {};
    var mode = s.mode === "solid" ? "manual" : (s.mode || "vitals");
    var manual = s.manual !== undefined && s.manual !== null ? s.manual : s.color;
    var grad = s.gradient;
    if (grad && grad.from && grad.to && mode !== "rainbow") { manual = { from: grad.from, to: grad.to }; mode = "manual"; }
    var rainbow = s.rainbow || {};
    if (s.rainbow_ms !== undefined && s.rainbow_ms !== null && rainbow.period_ms === undefined)
      rainbow = { period_ms: Number(s.rainbow_ms), sat: rainbow.sat, light: rainbow.light };
    var vitals = s.vitals;
    if ((!vitals || vitals.sev === undefined) && s.severity !== undefined && s.severity !== null && !isNaN(Number(s.severity)))
      vitals = Object.assign({}, vitals || {}, { sev: clamp01(Number(s.severity)) });
    return { base: s.base || "#ffffff", mode: mode, manual: manual, rainbow: rainbow, vitals: vitals, t0: s.t0 };
  }

  function effectiveColor(rawState, now) {
    var state = normalizeState(rawState);
    var base = state.base || "#ffffff";
    var mode = state.mode || "vitals";
    if (mode === "manual" && state.manual) {
      var man = state.manual;
      if (typeof man === "object" && (man.from || man.to)) {
        return { mode: "manual", gradient: { from: man.from || base, to: man.to || base }, color: man.from || base, sev: null };
      }
      return { mode: "manual", color: String(man), sev: sevFromColor(base, String(man)) };
    }
    if (mode === "rainbow") {
      var t0 = Number(state.t0) || 0;
      return { mode: "rainbow", color: rainbowColor((Number(now) || 0) - t0, state.rainbow), sev: null };
    }
    var sev = sevFromVitals(state.vitals);
    return { mode: "vitals", color: sevColor(base, sev), sev: sev, metric: (state.vitals || {}).metric || null };
  }

  // ── tooltip + mute state machine ──────────────────────────────────────────────────────────
  function muteFor(mutes, metric) {
    if (!Array.isArray(mutes)) return null;
    for (var i = 0; i < mutes.length; i++) if (mutes[i] && mutes[i].metric === metric) return mutes[i];
    return null;
  }

  function clearMute(mutes, metric) {
    if (!Array.isArray(mutes)) return [];
    return mutes.filter(function (m) { return !m || m.metric !== metric; });
  }

  /** the dismiss button: mute THIS incident at the severity it had when he waved it away */
  function applyMute(mutes, metric, sev, now) {
    var next = clearMute(mutes, metric);
    next.push({ metric: metric || "unknown", sev: clamp01(sev), at: Number(now) || 0 });
    return next;
  }

  /** human-readable, spoken-friendly, names WHICH metric and the numbers behind it */
  function tooltipText(vitals) {
    var v = vitals || {};
    var sev = sevFromVitals(v);
    var bits = [];
    bits.push((v.metric || "vitals") + " " + Math.round(sev * 100) + "%");
    if (v.detail) bits.push(String(v.detail));
    var n = v.nums || {};
    Object.keys(n).forEach(function (k) { bits.push(k + " " + n[k]); });
    if (!v.detail && !Object.keys(n).length && v.level !== undefined) bits.push("pressure level " + v.level);
    if (!v.detail && v.availPct !== undefined) bits.push("avail " + v.availPct + "%");
    return bits.join(" · ");
  }

  /**
   * THE TOOLTIP DECISION.
   *   in = {sev, metric, vitals?, hovering, now, cfg:{threshold, rearm}, mutes}
   *   out = {armed, show, muted, reason, mutes, text, sev, metric}
   *
   * ARMED is about the machine (past the red threshold, not muted); SHOW is about his cursor
   * (hover, no click, no focus). Splitting them is what lets the same machine drive a headless
   * test and a real hover, and lets a caller ask "would this show if he hovered right now?".
   *
   * The mute is per-METRIC and per-INCIDENT: it dies when the incident ends (severity falls back
   * under the threshold) and it dies when the incident worsens drastically (+cfg.rearm), which is
   * exactly his "reshow on severity jumps".
   */
  function tooltipDecide(input) {
    var i = input || {};
    var cfg = i.cfg || {};
    var threshold = cfg.threshold === undefined ? C.THRESHOLD : Number(cfg.threshold);
    var rearm = cfg.rearm === undefined ? C.REARM : Number(cfg.rearm);
    var vit = i.vitals || {};
    var sev = i.sev === undefined || i.sev === null ? sevFromVitals(vit) : clamp01(Number(i.sev));
    var metric = i.metric || vit.metric || "vitals";
    var mutes = Array.isArray(i.mutes) ? i.mutes.slice() : [];
    var text = i.text || tooltipText(vit.metric || vit.nums || vit.detail !== undefined ? vit : { metric: metric, sev: sev });

    if (sev < threshold) {
      // incident over — the mute for this metric dies with it, so the NEXT incident shows again
      return { armed: false, show: false, muted: false, reason: "below-threshold",
               mutes: clearMute(mutes, metric), text: text, sev: sev, metric: metric };
    }
    var m = muteFor(mutes, metric);
    if (m) {
      // THE CAP CLAUSE: rearm is additive, but severity stops at 1 (fully red = bad). Dismissing
      // at 0.9 with rearm 0.15 would otherwise need 1.05 — unreachable, i.e. muted forever. So the
      // reshow bar is min(1, muteSev + rearm) AND strictly worse than when he waved it away.
      var bar = Math.min(1, clamp01(m.sev) + rearm);
      if (sev < bar || sev <= clamp01(m.sev)) {
        return { armed: false, show: false, muted: true, reason: "muted",
                 mutes: mutes, text: text, sev: sev, metric: metric };
      }
      mutes = clearMute(mutes, metric);        // severity jump: it worsened drastically — reshow
      return { armed: true, show: !!i.hovering, muted: false, reason: "severity-jump",
               mutes: mutes, text: text, sev: sev, metric: metric };
    }
    return { armed: true, show: !!i.hovering, muted: false, reason: i.hovering ? "hover" : "armed-not-hovering",
             mutes: mutes, text: text, sev: sev, metric: metric };
  }

  // ── visibility ledger (the ring's right-click checklist) ──────────────────────────────────
  // Shape is a LIST of {name, visible, at, by} on purpose: it is mirrored to disk by the very
  // same bringup/board_persist.py that mirrors board.items (env-retargeted), whose write guard
  // only understands lists. Reuse over a second persistence engine.
  function visGet(list, name) {
    if (!Array.isArray(list)) return null;
    for (var i = 0; i < list.length; i++) if (list[i] && list[i].name === name) return list[i];
    return null;
  }

  function visSet(list, name, visible, now, by) {
    var next = (Array.isArray(list) ? list : []).filter(function (r) { return !r || r.name !== name; });
    next.push({ name: name, visible: !!visible, at: Number(now) || 0, by: by || "ring-menu" });
    next.sort(function (a, b) { return String(a.name).localeCompare(String(b.name)); });
    return next;
  }

  /** toggle one element; `current` is what the overlay says NOW (the live truth beats the file) */
  function visToggle(list, name, current, now, by) {
    var rec = visGet(list, name);
    var isVisible = current === undefined || current === null ? (rec ? rec.visible : true) : !!current;
    return { list: visSet(list, name, !isVisible, now, by), visible: !isVisible };
  }

  /**
   * "show / hide all OTHER elements" — every managed element except the ring itself.
   * The ring is never hidden by its own menu: it is the only way back.
   */
  function visAllOthers(list, elements, ringName, visible, now, by) {
    var next = Array.isArray(list) ? list.slice() : [];
    var touched = [];
    (elements || []).forEach(function (e) {
      var n = e && (e.name || e);
      if (!n || n === ringName) return;
      next = visSet(next, n, visible, now, by);
      touched.push(n);
    });
    return { list: next, touched: touched };
  }

  /** what the menu should draw right now: live elements + their persisted intent */
  function visChecklist(list, elements, ringName) {
    return (elements || []).filter(function (e) { return e && e.name && e.name !== ringName; })
      .map(function (e) {
        var rec = visGet(list, e.name);
        return { name: e.name, id: e.id, visible: e.visible !== undefined ? !!e.visible : (rec ? rec.visible : true),
                 remembered: rec ? !!rec.visible : null };
      })
      .sort(function (a, b) { return String(a.name).localeCompare(String(b.name)); });
  }

  // ── geometry (RING geometry, never element scale) ─────────────────────────────────────────
  /** the host box a ring of radius r and stroke s needs, glow included */
  function ringBox(r, stroke, pad) {
    var p = pad === undefined ? C.GLOW_PAD : Number(pad);
    var side = Math.max(2, Math.round(2 * (Number(r) + Number(stroke) / 2 + p)));
    return { w: side, h: side };
  }

  function boxFromCenter(cx, cy, w, h) {
    return { x: Math.round(cx - w / 2), y: Math.round(cy - h / 2) };
  }

  function centerOf(box) {
    return { cx: Math.round(box.x + box.w / 2), cy: Math.round(box.y + box.h / 2) };
  }

  /**
   * THE GEOMETRY PATCH. `prev` is the live box {x,y,w,h} plus current {r,stroke}; `next` is any
   * subset of {r, stroke, cx, cy, pad}. Radius changes keep the CENTRE pinned — his ring must
   * grow, not walk. Position moves the centre and leaves the radius alone.
   */
  function geomPatch(prev, next) {
    prev = prev || {}; next = next || {};
    var r = next.r === undefined ? Number(prev.r || 55) : Math.max(1, Number(next.r));
    var stroke = next.stroke === undefined ? Number(prev.stroke || 10) : Math.max(1, Number(next.stroke));
    var pad = next.pad === undefined ? (prev.pad === undefined ? C.GLOW_PAD : Number(prev.pad)) : Number(next.pad);
    var box = ringBox(r, stroke, pad);
    var c = (next.cx !== undefined || next.cy !== undefined)
      ? { cx: next.cx === undefined ? centerOf(prev).cx : Math.round(next.cx),
          cy: next.cy === undefined ? centerOf(prev).cy : Math.round(next.cy) }
      : centerOf(prev);
    var pos = boxFromCenter(c.cx, c.cy, box.w, box.h);
    return { r: r, stroke: stroke, pad: pad, w: box.w, h: box.h, x: pos.x, y: pos.y, cx: c.cx, cy: c.cy };
  }

  return {
    C: C,
    parseColor: parseColor, hex: hex,
    sevColor: sevColor, sevFromColor: sevFromColor, rainbowColor: rainbowColor,
    pressureSev: pressureSev, sevFromVitals: sevFromVitals, availFromSev: availFromSev,
    normalizeState: normalizeState, effectiveColor: effectiveColor,
    muteFor: muteFor, clearMute: clearMute, applyMute: applyMute,
    tooltipText: tooltipText, tooltipDecide: tooltipDecide,
    visGet: visGet, visSet: visSet, visToggle: visToggle, visAllOthers: visAllOthers, visChecklist: visChecklist,
    ringBox: ringBox, boxFromCenter: boxFromCenter, centerOf: centerOf, geomPatch: geomPatch,
  };
});
