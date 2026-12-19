/* Genesis Lab — Interactive Live Mini Genesis Workbench & Evolving Micro-World Diorama */
(function (global) {
  'use strict';

  const DATA = global.GENESIS_DATA;

  function clamp(v, lo, hi) {
    return v < lo ? lo : v > hi ? hi : v;
  }

  function lerp(a, b, t) {
    return a + (b - a) * t;
  }

  function hexToRgba(hex, alpha) {
    const h = hex.replace('#', '');
    const n = parseInt(h, 16);
    const r = (n >> 16) & 255;
    const g = (n >> 8) & 255;
    const b = n & 255;
    return 'rgba(' + r + ',' + g + ',' + b + ',' + alpha + ')';
  }

  function GenesisWorkbench(canvas, audio, callbacks) {
    this.canvas = canvas;
    this.ctx = canvas.getContext('2d');
    this.audio = audio;
    this.cb = callbacks || {};
    this.lang = 'zh';

    this.width = 900;
    this.height = 540;
    this.dpr = Math.min(global.devicePixelRatio || 1, 2);

    // Core game state
    this.discovered = new Set(DATA.BASE_IDS);
    this.worldStage = 0;
    this.displayStage = 0;
    this.bonusEffects = new Set();
    this.orbs = [];
    this.history = [];
    this.nextOrbUid = 1;
    this.selectedOrbId = null;
    this.hoverOrbId = null;
    this.hoverCore = false;
    this.showFinaleBanner = false;
    this.statusToast = null;

    // Demo session snapshot isolation
    this.isDemo = false;
    this.savedSession = null;
    this.demoTimers = [];
    this.demoStepLabel = '';

    // Animation entities
    this.time = 0;
    this.lastTs = 0;
    this.dragging = null; // { orb, startX, startY, curX, curY, moved, partner, overCore }
    this.flights = [];    // synthesis or injection arcs
    this.particles = [];
    this.shockwaves = [];
    this.pillars = [];
    this.lightningBolts = [];
    this.weatherCue = null; // { type, age, duration }
    this.ambientStars = [];
    this.screenFlash = 0;

    this._initStars();
    this._bindEvents();
    this.resize();
    this.spawnInitialOrbs();
    this._emitState();
    this._draw();
    this._loop = this._loop.bind(this);
    this.rafId = global.requestAnimationFrame(this._loop);
  }

  GenesisWorkbench.prototype._initStars = function () {
    this.ambientStars = [];
    for (let i = 0; i < 110; i++) {
      this.ambientStars.push({
        x: Math.random(),
        y: Math.random(),
        r: 0.7 + Math.random() * 1.9,
        phase: Math.random() * Math.PI * 2,
        speed: 0.8 + Math.random() * 2.1,
        hue: Math.random() < 0.25 ? '#F3C46B' : Math.random() < 0.5 ? '#6DF7EF' : '#EAF2FF',
        fourPoint: Math.random() < 0.28
      });
    }
  };

  GenesisWorkbench.prototype.setLang = function (lang) {
    this.lang = lang;
    this._emitState();
  };

  GenesisWorkbench.prototype.elName = function (id) {
    const el = DATA.ELEMENT_BY_ID[id];
    if (!el) return id;
    return this.lang === 'en' ? el.nameEn : el.nameZh;
  };

  GenesisWorkbench.prototype.resize = function () {
    const rect = this.canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    this.width = rect.width;
    this.height = rect.height;
    this.dpr = Math.min(global.devicePixelRatio || 1, 2);
    this.canvas.width = Math.round(this.width * this.dpr);
    this.canvas.height = Math.round(this.height * this.dpr);
    this._updateSlotPositions();
  };

  GenesisWorkbench.prototype._getLayout = function () {
    const w = this.width;
    const h = this.height;
    const compact = w < 520;
    const cx = w * 0.5;
    const cy = compact ? h * 0.43 : h * 0.42;
    const rx = clamp(w * (compact ? 0.37 : 0.29), 112, 238);
    const ry = rx * 0.35;
    const orbRadius = clamp(w * 0.028, 17, 22);
    return { w: w, h: h, cx: cx, cy: cy, rx: rx, ry: ry, orbRadius: orbRadius, compact: compact };
  };

  GenesisWorkbench.prototype._slotPosition = function (slotIndex) {
    const L = this._getLayout();
    const count = 8;
    // Arrange 8 slots along a graceful front crescent arc below/around the pedestal
    const order = [3, 4, 2, 5, 1, 6, 0, 7];
    const posIdx = order[slotIndex % count];
    const t = posIdx / (count - 1); // 0..1 left to right
    const angle = lerp(Math.PI * 0.86, Math.PI * 0.14, t);
    const spreadX = Math.min(L.w * 0.43, L.rx * 1.48);
    const baseY = L.cy + L.ry * 1.18 + (L.compact ? 26 : 34);
    const arcLift = Math.sin(angle) * (L.compact ? 24 : 34);
    return {
      x: L.cx + Math.cos(angle) * spreadX,
      y: clamp(baseY + arcLift * 0.55, L.cy + L.ry + 20, L.h - L.orbRadius - 30)
    };
  };

  GenesisWorkbench.prototype._updateSlotPositions = function () {
    for (let i = 0; i < this.orbs.length; i++) {
      const orb = this.orbs[i];
      const pos = this._slotPosition(orb.slot);
      orb.homeX = pos.x;
      orb.homeY = pos.y;
      if (!this.dragging || this.dragging.orb !== orb) {
        if (!orb.returning) {
          orb.x = pos.x;
          orb.y = pos.y;
        }
      }
    }
  };

  GenesisWorkbench.prototype._firstFreeSlot = function () {
    const used = new Set();
    for (let i = 0; i < this.orbs.length; i++) used.add(this.orbs[i].slot);
    for (let s = 0; s < 8; s++) {
      if (!used.has(s)) return s;
    }
    return -1;
  };

  GenesisWorkbench.prototype.spawnInitialOrbs = function () {
    this.orbs = [];
    this.selectedOrbId = null;
    for (let i = 0; i < DATA.BASE_IDS.length; i++) {
      const orb = this._createOrb(DATA.BASE_IDS[i], true);
      if (orb) orb.scale = 1.0;
    }
  };

  GenesisWorkbench.prototype._createOrb = function (elementId, silent) {
    if (this.orbs.length >= 8) {
      if (!silent) {
        this.showToast(
          this.lang === 'en' ? 'Workbench full (8/8) — combine or clear orbs first' : '台面已满（8/8）— 请先合成或清空部分元素球',
          '#F3C46B'
        );
      }
      return null;
    }
    const slot = this._firstFreeSlot();
    if (slot < 0) return null;
    const pos = this._slotPosition(slot);
    const orb = {
      uid: 'orb_' + (this.nextOrbUid++),
      elementId: elementId,
      slot: slot,
      homeX: pos.x,
      homeY: pos.y,
      x: pos.x,
      y: pos.y,
      scale: 0.15,
      phase: Math.random() * Math.PI * 2,
      returning: false,
      shake: 0,
      locked: false
    };
    this.orbs.push(orb);
    if (!silent) {
      this.audio.spawn();
      this._burstParticles(pos.x, pos.y, DATA.ELEMENT_BY_ID[elementId].accentColor, 10, 65);
    }
    return orb;
  };

  GenesisWorkbench.prototype.spawnElement = function (elementId) {
    if (this.isDemo) return null;
    if (!this.discovered.has(elementId)) return null;
    const orb = this._createOrb(elementId, false);
    if (orb) {
      this.selectedOrbId = orb.uid;
      this._emitState();
    }
    return orb;
  };

  GenesisWorkbench.prototype.clearTable = function () {
    if (this.isDemo) return;
    this.orbs = [];
    this.selectedOrbId = null;
    this.flights = [];
    this.spawnInitialOrbs();
    this.showToast(this.lang === 'en' ? 'Reset workbench to 4 base elements' : '已重置台面为基础四元素', '#6DF7EF');
    this._emitState();
  };

  GenesisWorkbench.prototype.resetProgress = function () {
    if (this.isDemo) this.exitDemo();
    this.discovered = new Set(DATA.BASE_IDS);
    this.worldStage = 0;
    this.bonusEffects = new Set();
    this.history = [];
    this.showFinaleBanner = false;
    this.flights = [];
    this.weatherCue = null;
    this.spawnInitialOrbs();
    this.showToast(this.lang === 'en' ? 'World returned to the void pedestal' : '世界已归零，等待第一滴水', '#F3C46B');
    this._emitState();
  };

  // Preview a specific stage from the timeline section
  GenesisWorkbench.prototype.previewStage = function (stageIdx) {
    if (this.isDemo) this.exitDemo();
    stageIdx = clamp(stageIdx, 0, 7);
    this.worldStage = stageIdx;
    // Unlock milestone ingredients up to stageIdx
    const stageElements = [
      [],
      ['water'],
      ['water', 'mud', 'island'],
      ['water', 'mud', 'island', 'steam', 'cloud', 'rain'],
      ['water', 'mud', 'island', 'steam', 'cloud', 'rain', 'plant'],
      ['water', 'mud', 'island', 'steam', 'cloud', 'rain', 'plant', 'life'],
      ['water', 'mud', 'island', 'steam', 'cloud', 'rain', 'plant', 'life', 'human', 'village'],
      ['water', 'mud', 'island', 'steam', 'cloud', 'rain', 'plant', 'life', 'human', 'village', 'star', 'galaxy', 'cosmos']
    ];
    const list = stageElements[stageIdx] || [];
    for (let i = 0; i < list.length; i++) this.discovered.add(list[i]);
    this.showFinaleBanner = stageIdx === 7;
    const L = this._getLayout();
    this._addShockwave(L.cx, L.cy, stageIdx === 7 ? '#6DF7EF' : '#F3C46B', L.rx * 1.4);
    this._burstParticles(L.cx, L.cy - 20, '#F3C46B', 28, 130);
    this.audio.evolve(stageIdx);
    const st = DATA.WORLD_STAGES[stageIdx];
    this.showToast(
      (this.lang === 'en' ? 'Preview Stage ' + (stageIdx + 1) + '/8: ' + st.titleEn : '已切换预览 · 阶段 ' + (stageIdx + 1) + '/8 ' + st.titleZh),
      '#6DF7EF'
    );
    this._emitState();
  };

  // Quick-play spectacle or recipe showcase (spawns missing ingredients temporarily if needed, unlocks, and runs real synthesis!)
  GenesisWorkbench.prototype.triggerQuickRecipe = function (aId, bId, autoInject) {
    if (this.isDemo) this.exitDemo();
    const rec = DATA.lookupRecipe(aId, bId);
    if (!rec) return;
    this.discovered.add(aId);
    this.discovered.add(bId);
    // Ensure room for 2 orbs
    while (this.orbs.length > 6) {
      this.orbs.shift();
    }
    const orbA = this._createOrb(aId, true);
    const orbB = this._createOrb(bId, true);
    if (!orbA || !orbB) return;
    const self = this;
    this._launchCombine(orbA, orbB, function (resultOrb) {
      if (autoInject && resultOrb) {
        global.setTimeout(function () {
          if (!self.isDemo && self.orbs.indexOf(resultOrb) !== -1) {
            if (self.worldStage === 0 && DATA.ELEMENT_BY_ID[resultOrb.elementId].bonusWorldEffect) {
              self.worldStage = 2; // Ensure island exists so rainbow/volcano looks dramatic
              self.discovered.add('island');
            }
            self._launchInject(resultOrb);
          }
        }, 560);
      }
    });
  };

  GenesisWorkbench.prototype.injectSelected = function () {
    if (this.isDemo) return;
    const orb = this.orbs.find(function (o) { return o.uid === this.selectedOrbId; }, this);
    if (!orb || orb.locked) return;
    this._launchInject(orb);
  };

  GenesisWorkbench.prototype.applyOracleStep = function () {
    if (this.isDemo) return;
    const hint = DATA.computeOracleHint(this.discovered, this.worldStage);
    if (hint.type === 'inject') {
      let existing = this.orbs.find(function (o) { return o.elementId === hint.targetId && !o.locked; });
      if (!existing) {
        if (this.orbs.length >= 8) this.orbs.shift();
        existing = this._createOrb(hint.targetId, false);
      }
      if (existing) this._launchInject(existing);
    } else if (hint.type === 'craft') {
      const r = hint.recipe;
      let orbA = this.orbs.find(function (o) { return o.elementId === r.a && !o.locked; });
      let orbB = this.orbs.find(function (o) { return o.elementId === r.b && !o.locked && o !== orbA; });
      if (!orbA) {
        if (this.orbs.length >= 8) {
          const idx = this.orbs.findIndex(function (o) { return o !== orbB && !o.locked; });
          if (idx >= 0) this.orbs.splice(idx, 1);
        }
        orbA = this._createOrb(r.a, true);
      }
      if (!orbB) {
        if (this.orbs.length >= 8) {
          const idx = this.orbs.findIndex(function (o) { return o !== orbA && !o.locked; });
          if (idx >= 0) this.orbs.splice(idx, 1);
        }
        orbB = this._createOrb(r.b, true);
      }
      if (orbA && orbB) {
        this._launchCombine(orbA, orbB);
      }
    } else {
      this.showToast(
        this.lang === 'en' ? 'All 40 elements & 8 world stages discovered!' : '全部 40 种元素与 8 阶段创世均已圆满！',
        '#F3C46B'
      );
    }
  };

  // Authentic 30s Auto Genesis Demo (isolated session, restores user state on exit!)
  GenesisWorkbench.prototype.startDemo = function () {
    if (this.isDemo) {
      this.exitDemo();
      return;
    }
    this.savedSession = {
      discovered: new Set(this.discovered),
      worldStage: this.worldStage,
      bonusEffects: new Set(this.bonusEffects),
      history: this.history.slice(),
      showFinaleBanner: this.showFinaleBanner,
      orbIds: this.orbs.map(function (o) { return o.elementId; })
    };
    this.isDemo = true;
    this.discovered = new Set(DATA.BASE_IDS);
    this.worldStage = 0;
    this.bonusEffects = new Set();
    this.history = [];
    this.orbs = [];
    this.flights = [];
    this.selectedOrbId = null;
    this.showFinaleBanner = false;
    this.weatherCue = null;

    // 21-beat ~28s authentic Genesis evolution + thunder + rainbow spectacle sequence
    const sequence = [
      { kind: 'inject', id: 'water', delay: 400 },
      { kind: 'craft', a: 'water', b: 'earth', delay: 1450 },
      { kind: 'craft', a: 'mud', b: 'earth', delay: 1400 },
      { kind: 'inject', id: 'island', delay: 1150 },
      { kind: 'craft', a: 'water', b: 'fire', delay: 1450 },
      { kind: 'craft', a: 'steam', b: 'wind', delay: 1350 },
      { kind: 'craft', a: 'cloud', b: 'fire', delay: 1450 },   // Dramatic 3D Lightning!
      { kind: 'craft', a: 'cloud', b: 'water', delay: 1550 },
      { kind: 'inject', id: 'rain', delay: 1150 },
      { kind: 'craft', a: 'earth', b: 'rain', delay: 1400 },
      { kind: 'inject', id: 'plant', delay: 1150 },
      { kind: 'craft', a: 'plant', b: 'water', delay: 1400 },
      { kind: 'inject', id: 'life', delay: 1150 },
      { kind: 'craft', a: 'life', b: 'earth', delay: 1350 },
      { kind: 'craft', a: 'human', b: 'island', delay: 1350 },
      { kind: 'inject', id: 'village', delay: 1200 },
      { kind: 'craft', a: 'fire', b: 'fire', delay: 1400 },
      { kind: 'craft', a: 'star', b: 'fire', delay: 1350 },
      { kind: 'craft', a: 'cloud', b: 'sun', delay: 1350 },    // Rainbow Prism!
      { kind: 'inject', id: 'rainbow', delay: 1150 },          // Rainbow Arch over Island!
      { kind: 'craft', a: 'star', b: 'star', delay: 1350 },
      { kind: 'craft', a: 'galaxy', b: 'village', delay: 1350 },
      { kind: 'inject', id: 'cosmos', delay: 1200 }            // Cosmic Finale!
    ];

    const self = this;
    let t = 0;
    this.demoTimers = [];
    sequence.forEach(function (step, idx) {
      t += step.delay;
      const tid = global.setTimeout(function () {
        if (!self.isDemo) return;
        self.demoStepLabel = (idx + 1) + ' / ' + sequence.length;
        if (step.kind === 'inject') {
          let orb = self.orbs.find(function (o) { return o.elementId === step.id && !o.locked; });
          if (!orb) {
            if (self.orbs.length >= 8) self.orbs.shift();
            orb = self._createOrb(step.id, true);
          }
          if (orb) self._launchInject(orb);
        } else {
          let orbA = self.orbs.find(function (o) { return o.elementId === step.a && !o.locked; });
          let orbB = self.orbs.find(function (o) { return o.elementId === step.b && !o.locked && o !== orbA; });
          if (!orbA) {
            if (self.orbs.length >= 8) self.orbs.shift();
            orbA = self._createOrb(step.a, true);
          }
          if (!orbB) {
            if (self.orbs.length >= 8) {
              const idxRm = self.orbs.findIndex(function (o) { return o !== orbA && !o.locked; });
              if (idxRm >= 0) self.orbs.splice(idxRm, 1);
            }
            orbB = self._createOrb(step.b, true);
          }
          if (orbA && orbB) self._launchCombine(orbA, orbB);
        }
        self._emitState();
      }, t);
      self.demoTimers.push(tid);
    });

    this.showToast(
      this.lang === 'en' ? '30s Guided Genesis Demo started (isolated sandbox)' : '30s 自动创世演示已启动（独立沙盒，退出后恢复原进度）',
      '#F3C46B'
    );
    this._emitState();
  };

  GenesisWorkbench.prototype.exitDemo = function () {
    if (!this.isDemo) return;
    for (let i = 0; i < this.demoTimers.length; i++) global.clearTimeout(this.demoTimers[i]);
    this.demoTimers = [];
    this.isDemo = false;
    this.demoStepLabel = '';
    this.flights = [];
    if (this.savedSession) {
      this.discovered = this.savedSession.discovered;
      this.worldStage = this.savedSession.worldStage;
      this.bonusEffects = this.savedSession.bonusEffects;
      this.history = this.savedSession.history;
      this.showFinaleBanner = this.savedSession.showFinaleBanner;
      this.orbs = [];
      for (let i = 0; i < this.savedSession.orbIds.length; i++) {
        this._createOrb(this.savedSession.orbIds[i], true);
      }
      this.savedSession = null;
    }
    this.showToast(
      this.lang === 'en' ? 'Exited demo — your previous workbench progress is intact' : '已退出演示，恢复你原本的实验台进度',
      '#6DF7EF'
    );
    this._emitState();
  };

  GenesisWorkbench.prototype.showToast = function (text, color) {
    this.statusToast = { text: text, color: color || '#6DF7EF', age: 0, duration: 3.6 };
  };

  GenesisWorkbench.prototype._emitState = function () {
    if (this.cb.onStateChange) {
      this.cb.onStateChange({
        discovered: this.discovered,
        worldStage: this.worldStage,
        bonusEffects: this.bonusEffects,
        orbs: this.orbs,
        history: this.history,
        selectedOrbId: this.selectedOrbId,
        isDemo: this.isDemo,
        demoStepLabel: this.demoStepLabel,
        showFinaleBanner: this.showFinaleBanner
      });
    }
  };

  // --- Interaction Handling (Pointer Events: mouse + touch) ---
  GenesisWorkbench.prototype._pointerPos = function (e) {
    const rect = this.canvas.getBoundingClientRect();
    return {
      x: (e.clientX - rect.left) * (this.width / rect.width),
      y: (e.clientY - rect.top) * (this.height / rect.height)
    };
  };

  GenesisWorkbench.prototype._hitOrb = function (x, y, excludeOrb) {
    const L = this._getLayout();
    const hitR = L.orbRadius + 10;
    for (let i = this.orbs.length - 1; i >= 0; i--) {
      const orb = this.orbs[i];
      if (orb === excludeOrb || orb.locked) continue;
      const dx = x - orb.x;
      const dy = y - orb.y;
      if (dx * dx + dy * dy <= hitR * hitR) return orb;
    }
    return null;
  };

  GenesisWorkbench.prototype._isInsideCore = function (x, y) {
    const L = this._getLayout();
    const dx = (x - L.cx) / (L.rx * 0.92);
    const dy = (y - (L.cy - 10)) / (L.ry * 1.55);
    return dx * dx + dy * dy <= 1.0;
  };

  GenesisWorkbench.prototype._nearestPartner = function (dragOrb, x, y) {
    const L = this._getLayout();
    const magnetDist = L.orbRadius * 3.1;
    let best = null;
    let bestD = magnetDist;
    for (let i = 0; i < this.orbs.length; i++) {
      const o = this.orbs[i];
      if (o === dragOrb || o.locked) continue;
      const d = Math.hypot(x - o.x, y - o.y);
      if (d < bestD) {
        bestD = d;
        best = o;
      }
    }
    return best;
  };

  GenesisWorkbench.prototype._bindEvents = function () {
    const self = this;
    const c = this.canvas;

    c.addEventListener('pointerdown', function (e) {
      if (self.isDemo) return;
      const pt = self._pointerPos(e);
      const hit = self._hitOrb(pt.x, pt.y);
      if (hit) {
        c.setPointerCapture(e.pointerId);
        self.audio.pick();
        self.dragging = {
          orb: hit,
          pointerId: e.pointerId,
          startX: pt.x,
          startY: pt.y,
          curX: pt.x,
          curY: pt.y,
          moved: false,
          partner: null,
          overCore: false
        };
      } else if (self._isInsideCore(pt.x, pt.y) && self.selectedOrbId) {
        const sel = self.orbs.find(function (o) { return o.uid === self.selectedOrbId && !o.locked; });
        if (sel) self._launchInject(sel);
      } else {
        self.selectedOrbId = null;
        self._emitState();
      }
    });

    c.addEventListener('pointermove', function (e) {
      const pt = self._pointerPos(e);
      if (self.dragging && self.dragging.pointerId === e.pointerId) {
        const d = self.dragging;
        d.curX = pt.x;
        d.curY = pt.y;
        if (!d.moved && Math.hypot(pt.x - d.startX, pt.y - d.startY) > 7) {
          d.moved = true;
          self.selectedOrbId = d.orb.uid;
        }
        if (d.moved) {
          d.orb.x = pt.x;
          d.orb.y = pt.y;
          d.orb.returning = false;
          d.partner = self._nearestPartner(d.orb, pt.x, pt.y);
          d.overCore = !d.partner && self._isInsideCore(pt.x, pt.y);
        }
      } else if (!self.isDemo) {
        const hOrb = self._hitOrb(pt.x, pt.y);
        self.hoverOrbId = hOrb ? hOrb.uid : null;
        self.hoverCore = !hOrb && !!self.selectedOrbId && self._isInsideCore(pt.x, pt.y);
        c.style.cursor = hOrb ? 'grab' : self.hoverCore ? 'pointer' : 'default';
      }
    });

    function finishDrag(e) {
      if (!self.dragging || self.dragging.pointerId !== e.pointerId) return;
      const d = self.dragging;
      self.dragging = null;
      if (d.moved) {
        if (d.partner) {
          self._launchCombine(d.orb, d.partner);
        } else if (d.overCore) {
          self._launchInject(d.orb);
        } else {
          d.orb.returning = true;
        }
      } else {
        // Click gesture: combine with previously selected orb, or toggle selection
        if (self.selectedOrbId && self.selectedOrbId !== d.orb.uid) {
          const prev = self.orbs.find(function (o) { return o.uid === self.selectedOrbId && !o.locked; });
          if (prev) {
            self._launchCombine(prev, d.orb);
            return;
          }
        }
        self.selectedOrbId = (self.selectedOrbId === d.orb.uid) ? null : d.orb.uid;
        self._emitState();
      }
    }

    c.addEventListener('pointerup', finishDrag);
    c.addEventListener('pointercancel', finishDrag);

    global.addEventListener('resize', function () {
      self.resize();
    });
  };

  // --- Synthesis & Injection Mechanics ---
  GenesisWorkbench.prototype._launchCombine = function (orbA, orbB, onResult) {
    if (!orbA || !orbB || orbA === orbB || orbA.locked || orbB.locked) return;
    const rec = DATA.lookupRecipe(orbA.elementId, orbB.elementId);
    this.selectedOrbId = null;

    if (!rec) {
      orbA.returning = true;
      orbB.returning = true;
      orbA.shake = 0.35;
      orbB.shake = 0.35;
      this.audio.reject();
      this.showToast(
        this.lang === 'en'
          ? this.elName(orbA.elementId) + ' + ' + this.elName(orbB.elementId) + ' did not react — try Oracle Hint!'
          : this.elName(orbA.elementId) + ' + ' + this.elName(orbB.elementId) + ' 暂无反应 — 可点击「神谕」获取线索',
        '#A9BDD9'
      );
      this._emitState();
      return;
    }

    orbA.locked = true;
    orbB.locked = true;
    const L = this._getLayout();
    const targetX = lerp((orbA.x + orbB.x) * 0.5, L.cx, 0.35);
    const targetY = clamp(lerp((orbA.y + orbB.y) * 0.5, L.cy + L.ry * 0.45, 0.35), L.cy - 40, L.h - 70);

    this.flights.push({
      kind: 'combine',
      orbA: orbA,
      orbB: orbB,
      ax0: orbA.x, ay0: orbA.y,
      bx0: orbB.x, by0: orbB.y,
      tx: targetX, ty: targetY,
      rec: rec,
      t: 0,
      duration: 0.40,
      onResult: onResult
    });
    this._emitState();
  };

  GenesisWorkbench.prototype._launchInject = function (orb) {
    if (!orb || orb.locked) return;
    const el = DATA.ELEMENT_BY_ID[orb.elementId];
    const nextStage = DATA.WORLD_STAGES[this.worldStage + 1] || null;
    const isNextMilestone = nextStage && nextStage.injectionId === orb.elementId;
    const isBonus = !!el.bonusWorldEffect;

    if (!isNextMilestone && !isBonus) {
      // Check if it's a future milestone
      const futureStage = DATA.WORLD_STAGES.find(function (s) { return s.injectionId === orb.elementId; });
      orb.returning = true;
      orb.shake = 0.32;
      this.audio.reject();
      if (futureStage && futureStage.index <= this.worldStage) {
        this.showToast(
          this.lang === 'en' ? 'Stage “' + futureStage.titleEn + '” already awakened!' : '「' + futureStage.titleZh + '」阶段早已点亮！',
          '#6DF7EF'
        );
      } else if (futureStage && nextStage) {
        this.showToast(
          this.lang === 'en'
            ? 'Inject ' + this.elName(nextStage.injectionId) + ' first before ' + this.elName(orb.elementId)
            : '请先投入「' + this.elName(nextStage.injectionId) + '」，再开启「' + futureStage.titleZh + '」',
          '#F3C46B'
        );
      } else {
        this.showToast(
          this.lang === 'en'
            ? this.elName(orb.elementId) + ' is a synthesis reagent — combine it with another orb!'
            : '「' + this.elName(orb.elementId) + '」为合成原料，请将它与另一颗元素球融合',
          '#A9BDD9'
        );
      }
      this._emitState();
      return;
    }

    if (isBonus && !isNextMilestone && this.worldStage === 0) {
      orb.returning = true;
      orb.shake = 0.32;
      this.audio.reject();
      this.showToast(
        this.lang === 'en' ? 'Inject Water first to awaken the ocean before adding scenery!' : '请先将「水」投入空环唤出海面，再点亮风景！',
        '#F3C46B'
      );
      this._emitState();
      return;
    }

    orb.locked = true;
    this.selectedOrbId = null;
    const L = this._getLayout();
    this.flights.push({
      kind: 'inject',
      orbA: orb,
      ax0: orb.x, ay0: orb.y,
      tx: L.cx, ty: L.cy - 14,
      isNextMilestone: isNextMilestone,
      nextStage: nextStage,
      bonusEffect: el.bonusWorldEffect,
      t: 0,
      duration: 0.44
    });
    this._emitState();
  };

  GenesisWorkbench.prototype._completeCombine = function (flight) {
    const rec = flight.rec;
    const resEl = DATA.ELEMENT_BY_ID[rec.result];
    // Remove consumed orbs
    this.orbs = this.orbs.filter(function (o) { return o !== flight.orbA && o !== flight.orbB; });

    const isFirst = !this.discovered.has(rec.result);
    this.discovered.add(rec.result);
    this.history.unshift({
      id: Date.now() + Math.random(),
      a: rec.a,
      b: rec.b,
      result: rec.result,
      firstDiscovery: isFirst
    });
    if (this.history.length > 20) this.history.length = 20;

    // Spawn result orb at synthesis impact point, then let it float gently to its slot
    const newOrb = this._createOrb(rec.result, true);
    if (newOrb) {
      newOrb.x = flight.tx;
      newOrb.y = flight.ty;
      newOrb.scale = 1.38;
      newOrb.returning = true;
      this.selectedOrbId = newOrb.uid;
    }

    // Trigger authentic VFX & Audio
    this.audio.playSynthesis(resEl);
    this._triggerSynthesisVfx(resEl, flight.tx, flight.ty);

    const eq = this.elName(rec.a) + ' + ' + this.elName(rec.b) + ' → ' + this.elName(rec.result);
    const badge = isFirst ? (this.lang === 'en' ? ' ✦ NEW!' : ' ✦ 首次发现！') : '';
    this.showToast(eq + badge, resEl.accentColor);
    this._emitState();

    if (flight.onResult) flight.onResult(newOrb);
  };

  GenesisWorkbench.prototype._completeInject = function (flight) {
    const orb = flight.orbA;
    const el = DATA.ELEMENT_BY_ID[orb.elementId];
    this.orbs = this.orbs.filter(function (o) { return o !== orb; });
    const L = this._getLayout();

    if (flight.isNextMilestone && flight.nextStage) {
      this.worldStage = flight.nextStage.index;
      this.audio.evolve(this.worldStage);
      this._addShockwave(L.cx, L.cy, '#F3C46B', L.rx * 1.45);
      this._addShockwave(L.cx, L.cy, '#6DF7EF', L.rx * 1.15);
      this._burstParticles(L.cx, L.cy - 18, el.accentColor, 34, 150);
      this.pillars.push({ x: L.cx, y: L.cy, color: this.worldStage === 7 ? '#6DF7EF' : '#F3C46B', age: 0, duration: 1.15 });
      if (this.worldStage === 7) {
        this.showFinaleBanner = true;
        this.weatherCue = { type: 'star_tease', age: 0, duration: 4.5 };
      }
      this.showToast(
        this.lang === 'en'
          ? '★ Stage ' + (this.worldStage + 1) + '/8 Awakened: ' + flight.nextStage.titleEn
          : '★ 世界演化 · 阶段 ' + (this.worldStage + 1) + '/8 ' + flight.nextStage.titleZh,
        '#F3C46B'
      );
    } else if (flight.bonusEffect) {
      const fresh = !this.bonusEffects.has(flight.bonusEffect);
      this.bonusEffects.add(flight.bonusEffect);
      this.audio.evolve(Math.min(this.worldStage + 1, 6));
      this._addShockwave(L.cx, L.cy, el.accentColor, L.rx * 1.25);
      this._burstParticles(L.cx, L.cy - 15, el.accentColor, 26, 120);
      const sc = el.scenery ? (this.lang === 'en' ? el.scenery.en : el.scenery.zh) : this.elName(el.id);
      this.showToast(
        (fresh ? '✦ ' : '✓ ') + (this.lang === 'en' ? 'Scenery Lit: ' + sc : '点亮风景 · 「' + sc + '」'),
        '#6DF7EF'
      );
    }

    // Keep workbench friendly: if all orbs were spent and not in demo, gently ensure base water/fire/earth/wind can still be spawned via tray
    this._emitState();
  };

  GenesisWorkbench.prototype._triggerSynthesisVfx = function (el, x, y) {
    const vfx = el.vfx || { tier: 'subtle', weather: null };
    const L = this._getLayout();

    if (vfx.tier === 'subtle') {
      this._addShockwave(x, y, el.accentColor, 76);
      this._burstParticles(x, y, el.primaryColor, 14, 95);
      this._burstParticles(x, y, el.accentColor, 10, 120);
    } else if (vfx.tier === 'iconic') {
      this._addShockwave(x, y, '#F3C46B', 130);
      this._addShockwave(x, y, el.accentColor, 95);
      this._burstParticles(x, y, el.primaryColor, 22, 135);
      this._burstParticles(x, y, '#F3C46B', 16, 160);
      this.pillars.push({ x: x, y: y, color: el.accentColor, age: 0, duration: 0.9 });
    } else {
      // Weather & Celestial spectacle!
      this._addShockwave(x, y, el.accentColor, 165);
      this._burstParticles(x, y, el.accentColor, 28, 170);
      this.pillars.push({ x: x, y: y, color: el.accentColor, age: 0, duration: 1.05 });

      if (vfx.weather === 'lightning' || vfx.weather === 'storm') {
        this._spawnLightningStrike(x, y);
        this.screenFlash = 0.55;
        this.weatherCue = { type: vfx.weather, age: 0, duration: 3.4 };
      } else if (vfx.weather) {
        this.weatherCue = { type: vfx.weather, age: 0, duration: 3.8 };
      }
    }
  };

  GenesisWorkbench.prototype._spawnLightningStrike = function (tx, ty) {
    // 18-segment forked bolt descending from top sky to pedestal point!
    const startX = tx + (Math.random() - 0.5) * 90;
    const startY = 0;
    const segs = 18;
    const pts = [{ x: startX, y: startY }];
    for (let i = 1; i < segs; i++) {
      const t = i / segs;
      const jitter = (1 - Math.abs(t - 0.5) * 1.4) * 34;
      pts.push({
        x: lerp(startX, tx, t) + (Math.random() - 0.5) * jitter,
        y: lerp(startY, ty, t)
      });
    }
    pts.push({ x: tx, y: ty });

    const branches = [];
    for (let b = 0; b < 5; b++) {
      const originIdx = 3 + Math.floor(Math.random() * 11);
      const o = pts[originIdx];
      const dir = Math.random() < 0.5 ? -1 : 1;
      const bPts = [{ x: o.x, y: o.y }];
      let cx = o.x;
      let cy = o.y;
      for (let s = 0; s < 4; s++) {
        cx += dir * (14 + Math.random() * 20);
        cy += 16 + Math.random() * 22;
        bPts.push({ x: cx, y: cy });
      }
      branches.push(bPts);
    }

    this.lightningBolts.push({ pts: pts, branches: branches, age: 0, duration: 0.62 });
  };

  GenesisWorkbench.prototype._addShockwave = function (x, y, color, maxR) {
    this.shockwaves.push({ x: x, y: y, color: color, maxR: maxR, age: 0, duration: 0.62 });
  };

  GenesisWorkbench.prototype._burstParticles = function (x, y, color, count, speed) {
    for (let i = 0; i < count; i++) {
      const ang = Math.random() * Math.PI * 2;
      const sp = (0.35 + Math.random() * 0.85) * speed;
      this.particles.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * sp,
        vy: Math.sin(ang) * sp - 18,
        r: 1.5 + Math.random() * 2.8,
        color: color,
        age: 0,
        duration: 0.45 + Math.random() * 0.55
      });
    }
  };

  // --- Update & Render Loop ---
  GenesisWorkbench.prototype._loop = function (ts) {
    const dt = this.lastTs ? Math.min((ts - this.lastTs) / 1000, 0.05) : 0.016;
    this.lastTs = ts;
    this.time += dt;
    this._update(dt);
    this._draw();
    this.rafId = global.requestAnimationFrame(this._loop);
  };

  GenesisWorkbench.prototype._update = function (dt) {
    this.displayStage = lerp(this.displayStage, this.worldStage, Math.min(1, dt * 4.5));
    if (this.screenFlash > 0) this.screenFlash = Math.max(0, this.screenFlash - dt * 1.9);

    // Orbs spring & scale
    for (let i = 0; i < this.orbs.length; i++) {
      const o = this.orbs[i];
      o.scale = lerp(o.scale, 1.0, Math.min(1, dt * 8));
      if (o.shake > 0) o.shake = Math.max(0, o.shake - dt);
      if (o.returning && (!this.dragging || this.dragging.orb !== o) && !o.locked) {
        o.x = lerp(o.x, o.homeX, Math.min(1, dt * 10));
        o.y = lerp(o.y, o.homeY, Math.min(1, dt * 10));
        if (Math.hypot(o.x - o.homeX, o.y - o.homeY) < 1.5) {
          o.x = o.homeX;
          o.y = o.homeY;
          o.returning = false;
        }
      }
    }

    // Flights
    for (let i = this.flights.length - 1; i >= 0; i--) {
      const f = this.flights[i];
      f.t += dt / f.duration;
      const u = clamp(f.t, 0, 1);
      const ease = u * u * (3 - 2 * u);
      const lift = Math.sin(u * Math.PI) * 52;
      f.orbA.x = lerp(f.ax0, f.tx, ease);
      f.orbA.y = lerp(f.ay0, f.ty, ease) - lift;
      if (Math.random() < 0.75) {
        this._burstParticles(f.orbA.x, f.orbA.y, DATA.ELEMENT_BY_ID[f.orbA.elementId].accentColor, 1, 22);
      }
      if (f.kind === 'combine' && f.orbB) {
        f.orbB.x = lerp(f.bx0, f.tx, ease);
        f.orbB.y = lerp(f.by0, f.ty, ease) - lift;
        if (Math.random() < 0.75) {
          this._burstParticles(f.orbB.x, f.orbB.y, DATA.ELEMENT_BY_ID[f.orbB.elementId].accentColor, 1, 22);
        }
      }
      if (f.t >= 1) {
        this.flights.splice(i, 1);
        if (f.kind === 'combine') this._completeCombine(f);
        else this._completeInject(f);
      }
    }

    // Particles
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i];
      p.age += dt;
      if (p.age >= p.duration) {
        this.particles.splice(i, 1);
        continue;
      }
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.vx *= 0.96;
      p.vy *= 0.96;
    }

    // Shockwaves
    for (let i = this.shockwaves.length - 1; i >= 0; i--) {
      const s = this.shockwaves[i];
      s.age += dt;
      if (s.age >= s.duration) this.shockwaves.splice(i, 1);
    }

    // Pillars
    for (let i = this.pillars.length - 1; i >= 0; i--) {
      const pl = this.pillars[i];
      pl.age += dt;
      if (pl.age >= pl.duration) this.pillars.splice(i, 1);
    }

    // Lightning bolts
    for (let i = this.lightningBolts.length - 1; i >= 0; i--) {
      const b = this.lightningBolts[i];
      b.age += dt;
      if (b.age >= b.duration) this.lightningBolts.splice(i, 1);
    }

    // Weather cue
    if (this.weatherCue) {
      this.weatherCue.age += dt;
      if (this.weatherCue.age >= this.weatherCue.duration) this.weatherCue = null;
    }

    if (this.statusToast) {
      this.statusToast.age += dt;
      if (this.statusToast.age >= this.statusToast.duration) this.statusToast = null;
    }
  };

  GenesisWorkbench.prototype._draw = function () {
    const ctx = this.ctx;
    const L = this._getLayout();
    const t = this.time;

    ctx.save();
    ctx.scale(this.dpr, this.dpr);

    // 1. Deep Cosmic Background Gradient (evolves richness at stage 7!)
    const cosmosMix = clamp((this.displayStage - 6) * 1.0, 0, 1);
    const bgGrad = ctx.createRadialGradient(L.cx, L.cy - 20, 20, L.cx, L.cy, Math.max(L.w, L.h) * 0.78);
    if (cosmosMix > 0.05) {
      bgGrad.addColorStop(0, '#142454');
      bgGrad.addColorStop(0.45, '#0B132C');
      bgGrad.addColorStop(1, '#050814');
    } else {
      bgGrad.addColorStop(0, '#101D38');
      bgGrad.addColorStop(0.55, '#091022');
      bgGrad.addColorStop(1, '#050812');
    }
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, L.w, L.h);

    // Cosmic nebula wash at Stage 7 or galaxy bonus
    if (cosmosMix > 0.05 || this.bonusEffects.has('galaxy_orbit')) {
      const nebAlpha = Math.max(cosmosMix * 0.34, this.bonusEffects.has('galaxy_orbit') ? 0.16 : 0);
      const neb = ctx.createRadialGradient(L.cx + L.rx * 0.5, L.cy - L.ry * 1.4, 10, L.cx, L.cy - 30, L.w * 0.55);
      neb.addColorStop(0, 'rgba(136,80,234,' + nebAlpha + ')');
      neb.addColorStop(0.45, 'rgba(38,108,210,' + (nebAlpha * 0.65) + ')');
      neb.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = neb;
      ctx.fillRect(0, 0, L.w, L.h);
    }

    // 2. Ambient Starfield (intensifies dramatically in Stage 7 Cosmic Finale!)
    const starBoost = 0.45 + cosmosMix * 0.75 + (this.weatherCue && this.weatherCue.type === 'star_tease' ? 0.45 : 0);
    for (let i = 0; i < this.ambientStars.length; i++) {
      const s = this.ambientStars[i];
      const tw = 0.45 + 0.55 * Math.sin(t * s.speed + s.phase);
      const alpha = clamp(tw * starBoost * (i < 55 ? 0.85 : cosmosMix * 0.95 + 0.12), 0, 1);
      if (alpha < 0.05) continue;
      const sx = s.x * L.w;
      const sy = s.y * L.h;
      ctx.fillStyle = hexToRgba(s.hue, alpha);
      if (s.fourPoint && (cosmosMix > 0.3 || i < 20)) {
        const sr = s.r * (1.8 + cosmosMix * 1.2);
        ctx.beginPath();
        ctx.moveTo(sx, sy - sr * 1.6);
        ctx.quadraticCurveTo(sx, sy, sx + sr * 1.6, sy);
        ctx.quadraticCurveTo(sx, sy, sx, sy + sr * 1.6);
        ctx.quadraticCurveTo(sx, sy, sx - sr * 1.6, sy);
        ctx.quadraticCurveTo(sx, sy, sx, sy - sr * 1.6);
        ctx.fill();
      } else {
        ctx.beginPath();
        ctx.arc(sx, sy, s.r, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    // 3. Back Sky Elements (Sun, Moon, Rainbow Arch, Astrolabe Outer Calibration Rings)
    this._drawBackAstrolabeRings(ctx, L, t, cosmosMix);
    this._drawSkyBonuses(ctx, L, t);

    // 4. Celestial Pedestal Base & Rim
    this._drawPedestal(ctx, L, t);

    // 5. Evolving Micro-World Diorama (Stages 0 → 7 + 15 Bonus Sceneries)
    this._drawDiorama(ctx, L, t, cosmosMix);

    // 6. Front Tilted Golden Orbital Track (wrapping in front of the island like cover art!)
    this._drawFrontOrbitalArc(ctx, L, t, cosmosMix);

    // 7. Light Pillars & Weather Spectacles
    this._drawPillars(ctx, L);
    this._drawWeatherCue(ctx, L, t);
    this._drawLightningBolts(ctx);

    // 8. Magnetic Attraction Arcs & Pedestal Drop Target Prompt
    this._drawMagneticCue(ctx, L, t);

    // 9. Shockwaves & Particles
    this._drawShockwaves(ctx);
    this._drawParticles(ctx);

    // 10. Floating Element Orbs (front crescent)
    this._drawOrbs(ctx, L, t);

    // 11. Lightning atmospheric flash overlay
    if (this.screenFlash > 0.01) {
      ctx.fillStyle = 'rgba(218, 200, 255, ' + (this.screenFlash * 0.32) + ')';
      ctx.fillRect(0, 0, L.w, L.h);
    }

    // 12. Cosmic Finale poetic caption or toast
    this._drawOverlayBanners(ctx, L);

    ctx.restore();
  };

  GenesisWorkbench.prototype._drawBackAstrolabeRings = function (ctx, L, t, cosmosMix) {
    ctx.save();
    ctx.translate(L.cx, L.cy - 18);
    const outerR = L.rx * (1.12 + cosmosMix * 0.16);
    ctx.strokeStyle = 'rgba(243, 196, 107, ' + (0.16 + cosmosMix * 0.18) + ')';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.arc(0, 0, outerR, 0, Math.PI * 2);
    ctx.stroke();

    ctx.strokeStyle = 'rgba(109, 247, 239, ' + (0.11 + cosmosMix * 0.16) + ')';
    ctx.setLineDash([3, 7]);
    ctx.beginPath();
    ctx.arc(0, 0, outerR * 1.11, 0, Math.PI * 2);
    ctx.stroke();
    ctx.setLineDash([]);

    // Rotating graduation ticks
    ctx.rotate(t * 0.06);
    for (let i = 0; i < 24; i++) {
      const a = (i / 24) * Math.PI * 2;
      const len = i % 6 === 0 ? 9 : 4;
      ctx.strokeStyle = i % 6 === 0 ? 'rgba(243, 196, 107, 0.45)' : 'rgba(243, 196, 107, 0.18)';
      ctx.beginPath();
      ctx.moveTo(Math.cos(a) * (outerR - len), Math.sin(a) * (outerR - len));
      ctx.lineTo(Math.cos(a) * outerR, Math.sin(a) * outerR);
      ctx.stroke();
    }
    ctx.restore();

    // Back half of tilted golden star orbit
    ctx.save();
    ctx.translate(L.cx, L.cy - 22);
    ctx.rotate(-0.22);
    ctx.strokeStyle = 'rgba(243, 196, 107, ' + (0.28 + cosmosMix * 0.34) + ')';
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    ctx.ellipse(0, 0, L.rx * 1.26, L.ry * 0.85, 0, Math.PI, Math.PI * 2);
    ctx.stroke();
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawSkyBonuses = function (ctx, L, t) {
    // Rainbow Arch (bonus effect or transient weather cue)
    const showRainbow = this.bonusEffects.has('rainbow_arch') || (this.weatherCue && this.weatherCue.type === 'rainbow');
    if (showRainbow) {
      const alpha = this.bonusEffects.has('rainbow_arch')
        ? 0.84
        : Math.sin(clamp(this.weatherCue.age / this.weatherCue.duration, 0, 1) * Math.PI) * 0.92;
      const colors = ['#FF4D6D', '#FF9248', '#FFE156', '#4CE088', '#38C6FF', '#6F7BF7', '#B66DFF'];
      ctx.save();
      ctx.globalAlpha = alpha;
      const baseR = L.rx * 0.88;
      for (let i = 0; i < colors.length; i++) {
        ctx.strokeStyle = colors[i];
        ctx.lineWidth = 4.2;
        ctx.beginPath();
        ctx.arc(L.cx, L.cy + 8, baseR - i * 4.3, Math.PI * 1.07, Math.PI * 1.93);
        ctx.stroke();
      }
      ctx.restore();
    }

    // Sun Halo
    if (this.bonusEffects.has('sun_halo') || (this.weatherCue && this.weatherCue.type === 'sunburst')) {
      const sx = L.cx - L.rx * 0.72;
      const sy = L.cy - L.ry * 2.25;
      const sg = ctx.createRadialGradient(sx, sy, 4, sx, sy, 46);
      sg.addColorStop(0, '#FFF8BE');
      sg.addColorStop(0.35, 'rgba(255, 168, 52, 0.85)');
      sg.addColorStop(1, 'rgba(255, 168, 52, 0)');
      ctx.fillStyle = sg;
      ctx.beginPath();
      ctx.arc(sx, sy, 46, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#FFF7B8';
      ctx.beginPath();
      ctx.arc(sx, sy, 13, 0, Math.PI * 2);
      ctx.fill();
    }

    // Moon Reflection
    if (this.bonusEffects.has('moon_reflection')) {
      const mx = L.cx + L.rx * 0.74;
      const my = L.cy - L.ry * 2.15;
      const mg = ctx.createRadialGradient(mx, my, 4, mx, my, 36);
      mg.addColorStop(0, 'rgba(210, 224, 255, 0.55)');
      mg.addColorStop(1, 'rgba(170, 185, 247, 0)');
      ctx.fillStyle = mg;
      ctx.beginPath();
      ctx.arc(mx, my, 36, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#EBF2FF';
      ctx.beginPath();
      ctx.arc(mx, my, 12, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#0D1731';
      ctx.beginPath();
      ctx.arc(mx + 5, my - 3, 10, 0, Math.PI * 2);
      ctx.fill();
    }
  };

  GenesisWorkbench.prototype._drawPedestal = function (ctx, L, t) {
    const coreHighlight = (this.dragging && this.dragging.overCore) || this.hoverCore;

    // Soft under-shadow
    ctx.save();
    const sh = ctx.createRadialGradient(L.cx, L.cy + 26, L.rx * 0.2, L.cx, L.cy + 26, L.rx * 1.25);
    sh.addColorStop(0, 'rgba(0, 0, 0, 0.65)');
    sh.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = sh;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy + 28, L.rx * 1.22, L.ry * 1.15, 0, 0, Math.PI * 2);
    ctx.fill();

    // Pedestal side bevel
    ctx.fillStyle = '#0B1326';
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy + 14, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = coreHighlight ? '#6DF7EF' : 'rgba(231, 172, 81, 0.72)';
    ctx.lineWidth = coreHighlight ? 2.6 : 2;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy + 14, L.rx, L.ry, 0, 0, Math.PI);
    ctx.stroke();

    // Pedestal top obsidian brass deck
    const deckGrad = ctx.createRadialGradient(L.cx, L.cy - 6, 10, L.cx, L.cy, L.rx);
    deckGrad.addColorStop(0, '#162749');
    deckGrad.addColorStop(0.76, '#101B34');
    deckGrad.addColorStop(1, '#0C1427');
    ctx.fillStyle = deckGrad;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.fill();

    // Outer brass ring
    ctx.strokeStyle = coreHighlight ? '#6DF7EF' : '#E7AC51';
    ctx.lineWidth = coreHighlight ? 2.5 : 1.8;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.stroke();

    // Inner alchemy track & cyan diamond inlays
    ctx.strokeStyle = 'rgba(231, 172, 81, 0.42)';
    ctx.lineWidth = 1.2;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx * 0.87, L.ry * 0.85, 0, 0, Math.PI * 2);
    ctx.stroke();

    for (let i = 0; i < 8; i++) {
      const a = (i / 8) * Math.PI * 2 + 0.19;
      const dx = L.cx + Math.cos(a) * L.rx * 0.935;
      const dy = L.cy + Math.sin(a) * L.ry * 0.92;
      ctx.fillStyle = i % 2 === 0 ? '#6DF7EF' : '#F3C46B';
      ctx.beginPath();
      ctx.moveTo(dx, dy - 3.5);
      ctx.lineTo(dx + 5, dy);
      ctx.lineTo(dx, dy + 3.5);
      ctx.lineTo(dx - 5, dy);
      ctx.closePath();
      ctx.fill();
    }

    // Core pulse ring when dragging orb toward world or stage 0 idle
    if (coreHighlight || this.worldStage === 0) {
      const pulse = 0.55 + 0.45 * Math.sin(t * 3.4);
      ctx.strokeStyle = coreHighlight
        ? 'rgba(109, 247, 239, ' + (0.6 + 0.4 * pulse) + ')'
        : 'rgba(243, 196, 107, ' + (0.25 + 0.3 * pulse) + ')';
      ctx.lineWidth = coreHighlight ? 3 : 1.6;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy, L.rx * (0.55 + pulse * 0.05), L.ry * (0.55 + pulse * 0.05), 0, 0, Math.PI * 2);
      ctx.stroke();
    }
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawDiorama = function (ctx, L, t, cosmosMix) {
    const s = this.displayStage;
    const seaRx = L.rx * 0.82;
    const seaRy = L.ry * 0.80;

    // Stage 0 Void Glow & Celestial Alchemy Sigil
    if (s < 0.95) {
      const voidA = clamp(1 - s, 0, 1);
      ctx.save();
      ctx.globalAlpha = voidA;
      const vg = ctx.createRadialGradient(L.cx, L.cy, 4, L.cx, L.cy, seaRx * 0.82);
      vg.addColorStop(0, 'rgba(109, 247, 239, 0.32)');
      vg.addColorStop(0.45, 'rgba(243, 196, 107, 0.14)');
      vg.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = vg;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy, seaRx * 0.82, seaRy * 0.82, 0, 0, Math.PI * 2);
      ctx.fill();

      // Rotating inner alchemy compass geometry
      ctx.strokeStyle = 'rgba(109, 247, 239, 0.36)';
      ctx.lineWidth = 1.1;
      for (let k = 0; k < 6; k++) {
        const a = t * 0.25 + (k / 6) * Math.PI * 2;
        const a2 = a + Math.PI * 2 / 3;
        ctx.beginPath();
        ctx.moveTo(L.cx + Math.cos(a) * seaRx * 0.52, L.cy + Math.sin(a) * seaRy * 0.52);
        ctx.lineTo(L.cx + Math.cos(a2) * seaRx * 0.52, L.cy + Math.sin(a2) * seaRy * 0.52);
        ctx.stroke();
      }

      // Floating translucent crystal seed hovering above empty pedestal
      const seedY = L.cy - 34 + Math.sin(t * 2.2) * 5;
      const sg = ctx.createRadialGradient(L.cx, seedY, 2, L.cx, seedY, 26);
      sg.addColorStop(0, 'rgba(255, 255, 255, 0.9)');
      sg.addColorStop(0.35, 'rgba(109, 247, 239, 0.55)');
      sg.addColorStop(1, 'rgba(109, 247, 239, 0)');
      ctx.fillStyle = sg;
      ctx.beginPath();
      ctx.arc(L.cx, seedY, 26, 0, Math.PI * 2);
      ctx.fill();

      ctx.fillStyle = '#B8FCFF';
      ctx.beginPath();
      ctx.moveTo(L.cx, seedY - 12);
      ctx.lineTo(L.cx + 8, seedY);
      ctx.lineTo(L.cx, seedY + 12);
      ctx.lineTo(L.cx - 8, seedY);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    }

    // Stage 1+: Luminous Ocean & Ripples
    if (s > 0.05) {
      const seaA = clamp(s, 0, 1);
      ctx.save();
      ctx.globalAlpha = seaA;
      const og = ctx.createRadialGradient(L.cx - seaRx * 0.18, L.cy - seaRy * 0.2, 8, L.cx, L.cy, seaRx);
      og.addColorStop(0, '#4EE3EC');
      og.addColorStop(0.55, '#1997D4');
      og.addColorStop(1, '#0C529E');
      ctx.fillStyle = og;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy, seaRx, seaRy, 0, 0, Math.PI * 2);
      ctx.fill();

      // Animated ripples
      const waveCount = this.bonusEffects.has('ocean_waves') ? 4 : 2;
      for (let w = 0; w < waveCount; w++) {
        const phase = (t * 0.42 + w / waveCount) % 1;
        ctx.strokeStyle = 'rgba(180, 252, 255, ' + ((1 - phase) * 0.48) + ')';
        ctx.lineWidth = this.bonusEffects.has('ocean_waves') ? 1.8 : 1.2;
        ctx.beginPath();
        ctx.ellipse(L.cx, L.cy, seaRx * (0.28 + phase * 0.68), seaRy * (0.28 + phase * 0.68), 0, 0, Math.PI * 2);
        ctx.stroke();
      }

      // Bonus: Orbiting Fish School
      if (this.bonusEffects.has('fish_school')) {
        for (let f = 0; f < 5; f++) {
          const fa = t * 1.15 + f * 0.34;
          const fx = L.cx + Math.cos(fa) * seaRx * 0.74;
          const fy = L.cy + Math.sin(fa) * seaRy * 0.74;
          ctx.fillStyle = '#FFE3A3';
          ctx.beginPath();
          ctx.ellipse(fx, fy, 4, 1.8, fa + Math.PI * 0.5, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    }

    // Stage 2+: Rising Faceted Island & Twin Peaks
    if (s > 1.05) {
      const isleT = clamp(s - 1, 0, 1);
      const greenT = clamp(s - 3, 0, 1); // turns verdant at stage 4
      ctx.save();
      ctx.globalAlpha = isleT;
      const liftY = (1 - isleT) * 28;

      // Sandy beach rim
      ctx.fillStyle = '#E5C47B';
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy - 2 + liftY, seaRx * 0.68, seaRy * 0.64, 0, 0, Math.PI * 2);
      ctx.fill();

      // Island terrain dome (shifts from stony ochre/teal to vibrant emerald green!)
      const domeColor = greenT > 0.35 ? '#2EA067' : '#5F786D';
      const domeDark = greenT > 0.35 ? '#1D6B4A' : '#43555A';
      const dg = ctx.createLinearGradient(L.cx - seaRx * 0.6, L.cy - 30, L.cx + seaRx * 0.6, L.cy + 20);
      dg.addColorStop(0, domeColor);
      dg.addColorStop(1, domeDark);
      ctx.fillStyle = dg;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy - 6 + liftY, seaRx * 0.62, seaRy * 0.55, 0, 0, Math.PI * 2);
      ctx.fill();

      // Main Twin Mountain Peaks (low-poly style!)
      const pkH = (L.compact ? 58 : 78) * isleT;
      // Left-center major peak
      ctx.fillStyle = '#536275';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.34, L.cy - 8 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.22, L.cy - 8 + liftY);
      ctx.closePath();
      ctx.fill();

      // Lit sunlit facet
      ctx.fillStyle = '#73859C';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.34, L.cy - 8 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx - seaRx * 0.02, L.cy - 8 + liftY);
      ctx.closePath();
      ctx.fill();

      // Snow cap
      ctx.fillStyle = '#EEF6FF';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.145, L.cy - 12 - pkH * 0.66 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.04, L.cy - 12 - pkH * 0.65 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.04, L.cy - 12 - pkH * 0.55 + liftY);
      ctx.closePath();
      ctx.fill();

      // Right secondary peak (turns into glowing Volcano if volcano_embers lit!)
      const rpkH = pkH * 0.68;
      ctx.fillStyle = this.bonusEffects.has('volcano_embers') ? '#6E322C' : '#49576B';
      ctx.beginPath();
      ctx.moveTo(L.cx + seaRx * 0.02, L.cy - 6 + liftY);
      ctx.lineTo(L.cx + seaRx * 0.24, L.cy - 10 - rpkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.44, L.cy - 6 + liftY);
      ctx.closePath();
      ctx.fill();

      if (this.bonusEffects.has('volcano_embers')) {
        const vx = L.cx + seaRx * 0.24;
        const vy = L.cy - 10 - rpkH + liftY;
        const lg = ctx.createRadialGradient(vx, vy, 2, vx, vy, 26);
        lg.addColorStop(0, '#FFE066');
        lg.addColorStop(0.45, 'rgba(255, 92, 34, 0.75)');
        lg.addColorStop(1, 'rgba(255, 92, 34, 0)');
        ctx.fillStyle = lg;
        ctx.beginPath();
        ctx.arc(vx, vy, 26, 0, Math.PI * 2);
        ctx.fill();
        for (let e = 0; e < 5; e++) {
          const et = (t * 0.8 + e * 0.2) % 1;
          ctx.fillStyle = 'rgba(255, 196, 80, ' + (1 - et) + ')';
          ctx.beginPath();
          ctx.arc(vx + Math.sin(t * 4 + e) * 7, vy - et * 32, 2.2 * (1 - et * 0.5), 0, Math.PI * 2);
          ctx.fill();
        }
      } else {
        ctx.fillStyle = '#E5F1FF';
        ctx.beginPath();
        ctx.moveTo(L.cx + seaRx * 0.16, L.cy - 10 - rpkH * 0.68 + liftY);
        ctx.lineTo(L.cx + seaRx * 0.24, L.cy - 10 - rpkH + liftY);
        ctx.lineTo(L.cx + seaRx * 0.31, L.cy - 10 - rpkH * 0.68 + liftY);
        ctx.closePath();
        ctx.fill();
      }

      // Winding waterfall/stream at stage 3+
      if (s >= 2.6) {
        ctx.strokeStyle = '#53D8FF';
        ctx.lineWidth = 4;
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(L.cx - seaRx * 0.03, L.cy - 22 + liftY);
        ctx.quadraticCurveTo(L.cx - seaRx * 0.16, L.cy - 2 + liftY, L.cx - seaRx * 0.22, L.cy + seaRy * 0.34 + liftY);
        ctx.stroke();
      }

      // Bonus: Amethyst Crystal Cluster
      if (this.bonusEffects.has('crystal_cluster')) {
        const cxp = L.cx - seaRx * 0.36;
        const cyp = L.cy - 4 + liftY;
        ctx.fillStyle = '#C96BFF';
        ctx.beginPath();
        ctx.moveTo(cxp - 6, cyp);
        ctx.lineTo(cxp - 1, cyp - 20);
        ctx.lineTo(cxp + 5, cyp);
        ctx.closePath();
        ctx.fill();
        ctx.fillStyle = '#FFD3FA';
        ctx.beginPath();
        ctx.moveTo(cxp + 2, cyp + 2);
        ctx.lineTo(cxp + 8, cyp - 13);
        ctx.lineTo(cxp + 12, cyp + 2);
        ctx.closePath();
        ctx.fill();
      }

      ctx.restore();
    }

    // Stage 4+: Stylized Pine Trees & Wildflowers
    if (s > 3.05) {
      const fA = clamp(s - 3, 0, 1);
      ctx.save();
      ctx.globalAlpha = fA;
      const trees = [
        { dx: -0.42, dy: -0.10, sc: 1.0 },
        { dx: -0.33, dy: -0.22, sc: 1.15 },
        { dx: -0.25, dy: -0.02, sc: 0.9 },
        { dx: -0.14, dy: 0.14, sc: 0.85 },
        { dx: 0.08, dy: -0.18, sc: 0.95 },
        { dx: 0.34, dy: 0.08, sc: 0.9 }
      ];
      if (this.bonusEffects.has('forest_grove')) {
        trees.push({ dx: -0.48, dy: 0.05, sc: 0.85 }, { dx: 0.24, dy: -0.04, sc: 1.05 });
      }
      for (let i = 0; i < trees.length; i++) {
        const tr = trees[i];
        const tx = L.cx + tr.dx * seaRx;
        const ty = L.cy + tr.dy * seaRy;
        const sway = Math.sin(t * 2 + i) * 1.4;
        const th = 19 * tr.sc * fA;
        ctx.fillStyle = '#5D3C27';
        ctx.fillRect(tx - 1.5, ty - 4, 3, 6);
        ctx.fillStyle = i % 2 === 0 ? '#1F7A52' : '#2C9D65';
        ctx.beginPath();
        ctx.moveTo(tx - 7 * tr.sc, ty - 3);
        ctx.lineTo(tx + sway, ty - 3 - th);
        ctx.lineTo(tx + 7 * tr.sc, ty - 3);
        ctx.closePath();
        ctx.fill();
      }

      if (this.bonusEffects.has('flower_meadow')) {
        const fl = [[-0.28, 0.14, '#FF6FA5'], [-0.18, 0.22, '#FFE066'], [0.05, 0.18, '#FF8AC6'], [0.21, 0.20, '#FFF199'], [-0.36, 0.18, '#FF75A0']];
        for (let i = 0; i < fl.length; i++) {
          ctx.fillStyle = fl[i][2];
          ctx.beginPath();
          ctx.arc(L.cx + fl[i][0] * seaRx, L.cy + fl[i][1] * seaRy, 2.7, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    }

    // Stage 5+: Spirit Deer & Orbiting Birds
    if (s > 4.05) {
      const lA = clamp(s - 4, 0, 1);
      ctx.save();
      ctx.globalAlpha = lA;
      // Glowing spirit deer silhouette near western meadow
      const deerX = L.cx - seaRx * 0.29 + Math.sin(t * 1.4) * 5;
      const deerY = L.cy + seaRy * 0.04 - Math.abs(Math.sin(t * 2.8)) * 3.5;
      ctx.fillStyle = this.bonusEffects.has('creature_companion') ? '#D79BFF' : '#89FFF3';
      ctx.shadowColor = '#89FFF3';
      ctx.shadowBlur = 8;
      ctx.beginPath();
      ctx.ellipse(deerX, deerY, 5.5, 3.2, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.beginPath();
      ctx.arc(deerX + 4.5, deerY - 5, 2.6, 0, Math.PI * 2);
      ctx.fill();
      ctx.shadowBlur = 0;

      // Orbiting white-gold seabirds
      for (let b = 0; b < 3; b++) {
        const ba = t * 0.95 + b * 2.1;
        const bx = L.cx + Math.cos(ba) * seaRx * 0.56;
        const by = L.cy - (L.compact ? 48 : 64) + Math.sin(ba * 2) * 10;
        const flap = Math.sin(t * 8 + b) * 3.5;
        ctx.strokeStyle = '#FFF4D2';
        ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.moveTo(bx - 5, by + flap);
        ctx.quadraticCurveTo(bx - 2, by - 3, bx, by);
        ctx.quadraticCurveTo(bx + 2, by - 3, bx + 5, by + flap);
        ctx.stroke();
      }
      ctx.restore();
    }

    // Stage 6+: Glowing Village Cottages, Creek Bridge, Lighthouse & Campfire
    if (s > 5.05) {
      const vA = clamp(s - 5, 0, 1);
      ctx.save();
      ctx.globalAlpha = vA;

      const houses = [
        { dx: 0.08, dy: 0.04 },
        { dx: 0.21, dy: 0.12 },
        { dx: 0.14, dy: -0.06 }
      ];
      for (let i = 0; i < houses.length; i++) {
        const hx = L.cx + houses[i].dx * seaRx;
        const hy = L.cy + houses[i].dy * seaRy;
        // House body
        ctx.fillStyle = '#E8D5BA';
        ctx.fillRect(hx - 6, hy - 9, 12, 9);
        // Warm roof
        ctx.fillStyle = '#B75D47';
        ctx.beginPath();
        ctx.moveTo(hx - 8, hy - 9);
        ctx.lineTo(hx, hy - 16);
        ctx.lineTo(hx + 8, hy - 9);
        ctx.closePath();
        ctx.fill();
        // Glowing amber window
        ctx.fillStyle = '#FFD97D';
        ctx.fillRect(hx - 2, hy - 6, 4, 4);
        // Subtle chimney smoke wisp
        const sm = (t * 0.65 + i * 0.33) % 1;
        ctx.fillStyle = 'rgba(235, 245, 255, ' + ((1 - sm) * 0.45) + ')';
        ctx.beginPath();
        ctx.arc(hx + 3 + Math.sin(t * 2 + i) * 3, hy - 16 - sm * 16, 2 + sm * 2.5, 0, Math.PI * 2);
        ctx.fill();
      }

      // Bonus: City Skyline Spires
      if (this.bonusEffects.has('city_skyline')) {
        const bx = L.cx - seaRx * 0.04;
        const by = L.cy + seaRy * 0.05;
        ctx.fillStyle = '#6B94AD';
        ctx.fillRect(bx - 5, by - 22, 9, 22);
        ctx.fillStyle = '#FFE29C';
        ctx.fillRect(bx - 2, by - 18, 3, 3);
        ctx.fillRect(bx - 2, by - 11, 3, 3);
      }

      // Bonus: Plaza Campfire Glow
      if (this.bonusEffects.has('campfire_glow')) {
        const fx = L.cx + seaRx * 0.03;
        const fy = L.cy + seaRy * 0.14;
        const fg = ctx.createRadialGradient(fx, fy, 1, fx, fy, 16);
        fg.addColorStop(0, '#FFF1A6');
        fg.addColorStop(0.5, 'rgba(243, 88, 38, 0.72)');
        fg.addColorStop(1, 'rgba(243, 88, 38, 0)');
        ctx.fillStyle = fg;
        ctx.beginPath();
        ctx.arc(fx, fy, 16, 0, Math.PI * 2);
        ctx.fill();
      }

      // Coastal Red-and-White Lighthouse (right shore!)
      const lx = L.cx + seaRx * 0.47;
      const ly = L.cy - seaRy * 0.04;
      ctx.fillStyle = '#F3EBDD';
      ctx.beginPath();
      ctx.moveTo(lx - 5, ly);
      ctx.lineTo(lx - 3, ly - 28);
      ctx.lineTo(lx + 3, ly - 28);
      ctx.lineTo(lx + 5, ly);
      ctx.closePath();
      ctx.fill();
      ctx.fillStyle = '#D9483B';
      ctx.fillRect(lx - 4, ly - 18, 8, 5);
      ctx.fillRect(lx - 3.5, ly - 28, 7, 4);
      // Lighthouse lantern glow + sweeping beam
      const lanternY = ly - 30;
      const beamAlpha = this.bonusEffects.has('lighthouse_beam') ? 0.45 : 0.22;
      const sweepAngle = Math.sin(t * 1.1) * 0.55;
      ctx.save();
      ctx.translate(lx, lanternY);
      ctx.rotate(sweepAngle);
      const beamGrad = ctx.createLinearGradient(0, 0, 75, 0);
      beamGrad.addColorStop(0, 'rgba(255, 224, 130, ' + beamAlpha + ')');
      beamGrad.addColorStop(1, 'rgba(255, 224, 130, 0)');
      ctx.fillStyle = beamGrad;
      ctx.beginPath();
      ctx.moveTo(0, 0);
      ctx.lineTo(76, -15);
      ctx.lineTo(76, 15);
      ctx.closePath();
      ctx.fill();
      ctx.restore();

      ctx.fillStyle = '#FFF4B0';
      ctx.beginPath();
      ctx.arc(lx, lanternY, 3.8, 0, Math.PI * 2);
      ctx.fill();

      ctx.restore();
    }

    // Stage 3+ Soft Floating Clouds & Gentle Rain (fades out softly when sunshine/rainbow/cosmos shines)
    if (s > 2.05) {
      const cloudA = clamp(s - 2, 0, 1) * (cosmosMix > 0.5 ? 0.35 : 0.85);
      ctx.save();
      ctx.globalAlpha = cloudA;
      const c1x = L.cx - seaRx * 0.36 + Math.sin(t * 0.45) * 14;
      const c1y = L.cy - (L.compact ? 64 : 88);
      this._drawCloudPuff(ctx, c1x, c1y, 1.0);
      const c2x = L.cx + seaRx * 0.34 + Math.cos(t * 0.38) * 12;
      const c2y = L.cy - (L.compact ? 56 : 76);
      this._drawCloudPuff(ctx, c2x, c2y, 0.82);

      // Gentle island drizzle during Rain stage (stage 3)
      if (s > 2.4 && s < 4.2) {
        ctx.strokeStyle = 'rgba(127, 231, 255, 0.48)';
        ctx.lineWidth = 1.2;
        for (let r = 0; r < 14; r++) {
          const rxp = L.cx + ((r - 6.5) * 14) + Math.sin(r * 7) * 5;
          const ryp = c1y + 12 + ((t * 110 + r * 29) % 68);
          ctx.beginPath();
          ctx.moveTo(rxp, ryp);
          ctx.lineTo(rxp - 2, ryp + 8);
          ctx.stroke();
        }
      }
      ctx.restore();
    }

    // Stage 7: Cosmic Starlight Pillar & Apex Crystal (matching cover art & screenshot_05!)
    if (cosmosMix > 0.05) {
      ctx.save();
      ctx.globalAlpha = cosmosMix;
      const beamX = L.cx - seaRx * 0.04;
      const beamGrad = ctx.createLinearGradient(beamX - 10, 0, beamX + 10, 0);
      beamGrad.addColorStop(0, 'rgba(109, 247, 239, 0)');
      beamGrad.addColorStop(0.5, 'rgba(146, 249, 255, 0.65)');
      beamGrad.addColorStop(1, 'rgba(109, 247, 239, 0)');
      ctx.fillStyle = beamGrad;
      ctx.fillRect(beamX - 10, 0, 20, L.cy - 20);

      // Floating Halo ring on beam
      ctx.strokeStyle = 'rgba(243, 196, 107, 0.85)';
      ctx.lineWidth = 1.6;
      ctx.beginPath();
      ctx.ellipse(beamX, L.cy - (L.compact ? 92 : 124), 22, 6.5, 0, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawCloudPuff = function (ctx, x, y, sc) {
    ctx.fillStyle = 'rgba(232, 228, 255, 0.82)';
    ctx.beginPath();
    ctx.arc(x - 14 * sc, y + 3 * sc, 10 * sc, 0, Math.PI * 2);
    ctx.arc(x, y - 2 * sc, 13 * sc, 0, Math.PI * 2);
    ctx.arc(x + 15 * sc, y + 3 * sc, 9.5 * sc, 0, Math.PI * 2);
    ctx.fill();
  };

  GenesisWorkbench.prototype._drawFrontOrbitalArc = function (ctx, L, t, cosmosMix) {
    ctx.save();
    ctx.translate(L.cx, L.cy - 22);
    ctx.rotate(-0.22);
    ctx.strokeStyle = 'rgba(243, 196, 107, ' + (0.36 + cosmosMix * 0.44) + ')';
    ctx.lineWidth = 1.4;
    ctx.beginPath();
    ctx.ellipse(0, 0, L.rx * 1.26, L.ry * 0.85, 0, 0, Math.PI);
    ctx.stroke();

    // Gliding star spark along the golden orbit
    const a = (t * 0.55) % (Math.PI * 2);
    const sx = Math.cos(a) * L.rx * 1.26;
    const sy = Math.sin(a) * L.ry * 0.85;
    ctx.fillStyle = '#FFF8DC';
    ctx.beginPath();
    ctx.arc(sx, sy, 2.8, 0, Math.PI * 2);
    ctx.fill();

    if (this.bonusEffects.has('star_orbit') || cosmosMix > 0.3) {
      const a2 = (t * 0.55 + Math.PI) % (Math.PI * 2);
      ctx.fillStyle = '#6DF7EF';
      ctx.beginPath();
      ctx.arc(Math.cos(a2) * L.rx * 1.26, Math.sin(a2) * L.ry * 0.85, 3.0, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawPillars = function (ctx) {
    for (let i = 0; i < this.pillars.length; i++) {
      const pl = this.pillars[i];
      const u = pl.age / pl.duration;
      const a = Math.sin(u * Math.PI) * 0.72;
      const w = 18 + (1 - u) * 20;
      const grad = ctx.createLinearGradient(pl.x - w, 0, pl.x + w, 0);
      grad.addColorStop(0, hexToRgba(pl.color, 0));
      grad.addColorStop(0.5, hexToRgba(pl.color, a));
      grad.addColorStop(1, hexToRgba(pl.color, 0));
      ctx.fillStyle = grad;
      ctx.fillRect(pl.x - w, 0, w * 2, pl.y + 10);
    }
  };

  GenesisWorkbench.prototype._drawWeatherCue = function (ctx, L, t) {
    if (!this.weatherCue) return;
    const w = this.weatherCue;
    const fade = Math.sin(clamp(w.age / w.duration, 0, 1) * Math.PI);
    ctx.save();
    ctx.globalAlpha = fade;

    if (w.type === 'rain' || w.type === 'storm') {
      const slant = w.type === 'storm' ? -22 : -6;
      const count = w.type === 'storm' ? 62 : 42;
      ctx.strokeStyle = w.type === 'storm' ? 'rgba(169, 160, 255, 0.75)' : 'rgba(127, 231, 255, 0.72)';
      ctx.lineWidth = 1.4;
      for (let i = 0; i < count; i++) {
        const rx = ((i * 73 + t * (w.type === 'storm' ? 320 : 120)) % (L.w + 80)) - 40;
        const ry = ((i * 47 + t * 440) % (L.h + 40)) - 20;
        ctx.beginPath();
        ctx.moveTo(rx, ry);
        ctx.lineTo(rx + slant, ry + 20);
        ctx.stroke();
      }
    } else if (w.type === 'snow') {
      ctx.fillStyle = 'rgba(228, 255, 255, 0.9)';
      for (let i = 0; i < 46; i++) {
        const sx = (i * 59 + Math.sin(t * 1.6 + i) * 28) % L.w;
        const sy = (i * 37 + t * 76) % L.h;
        ctx.beginPath();
        ctx.arc(sx < 0 ? sx + L.w : sx, sy, 1.8 + (i % 3) * 0.9, 0, Math.PI * 2);
        ctx.fill();
      }
    } else if (w.type === 'sunburst') {
      ctx.save();
      ctx.translate(L.cx, L.cy - 40);
      for (let r = 0; r < 12; r++) {
        const ang = (r / 12) * Math.PI * 2 + t * 0.25;
        ctx.fillStyle = 'rgba(255, 224, 120, 0.12)';
        ctx.beginPath();
        ctx.moveTo(0, 0);
        ctx.lineTo(Math.cos(ang - 0.08) * L.w, Math.sin(ang - 0.08) * L.w);
        ctx.lineTo(Math.cos(ang + 0.08) * L.w, Math.sin(ang + 0.08) * L.w);
        ctx.closePath();
        ctx.fill();
      }
      ctx.restore();
    }
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawLightningBolts = function (ctx) {
    for (let i = 0; i < this.lightningBolts.length; i++) {
      const bolt = this.lightningBolts[i];
      const u = bolt.age / bolt.duration;
      const alpha = Math.pow(1 - u, 1.4);
      ctx.save();
      // Violet outer plasma glow
      ctx.strokeStyle = 'rgba(151, 85, 255, ' + (alpha * 0.85) + ')';
      ctx.lineWidth = 10 * (1 - u * 0.4);
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      this._strokePath(ctx, bolt.pts);
      // White-gold sizzling core
      ctx.strokeStyle = 'rgba(255, 248, 200, ' + alpha + ')';
      ctx.lineWidth = 3.2;
      this._strokePath(ctx, bolt.pts);
      // 5 forked branches
      for (let b = 0; b < bolt.branches.length; b++) {
        ctx.strokeStyle = 'rgba(195, 155, 255, ' + (alpha * 0.85) + ')';
        ctx.lineWidth = 2.2;
        this._strokePath(ctx, bolt.branches[b]);
      }
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._strokePath = function (ctx, pts) {
    if (!pts.length) return;
    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i].x, pts[i].y);
    ctx.stroke();
  };

  GenesisWorkbench.prototype._drawMagneticCue = function (ctx, L, t) {
    if (!this.dragging || !this.dragging.moved) return;
    const d = this.dragging;

    if (d.partner) {
      const a = d.orb;
      const b = d.partner;
      const valid = !!DATA.lookupRecipe(a.elementId, b.elementId);
      const col = valid ? '#6DF7EF' : '#F3C46B';
      ctx.save();
      ctx.strokeStyle = col;
      ctx.lineWidth = valid ? 2.8 : 1.6;
      ctx.shadowColor = col;
      ctx.shadowBlur = 12;
      ctx.beginPath();
      const mx = (a.x + b.x) * 0.5 + Math.sin(t * 16) * 8;
      const my = (a.y + b.y) * 0.5 - 16 + Math.cos(t * 14) * 6;
      ctx.moveTo(a.x, a.y);
      ctx.quadraticCurveTo(mx, my, b.x, b.y);
      ctx.stroke();

      // Secondary arc shimmer
      ctx.globalAlpha = 0.55;
      ctx.beginPath();
      ctx.moveTo(a.x, a.y);
      ctx.quadraticCurveTo(mx - 10, my + 24, b.x, b.y);
      ctx.stroke();
      ctx.restore();
    } else if (d.overCore) {
      ctx.save();
      ctx.strokeStyle = '#F3C46B';
      ctx.lineWidth = 2.2;
      ctx.setLineDash([6, 5]);
      ctx.beginPath();
      ctx.moveTo(d.orb.x, d.orb.y);
      ctx.lineTo(L.cx, L.cy - 10);
      ctx.stroke();
      ctx.setLineDash([]);

      // Floating prompt pill
      const label = this.lang === 'en' ? 'Release to Inject into World' : '松手 · 投入微缩世界';
      ctx.font = '600 12px -apple-system, BlinkMacSystemFont, "PingFang SC", sans-serif';
      const tw = ctx.measureText(label).width;
      const px = L.cx - tw * 0.5 - 12;
      const py = L.cy - 34;
      ctx.fillStyle = 'rgba(11, 19, 38, 0.88)';
      ctx.strokeStyle = '#F3C46B';
      ctx.lineWidth = 1.2;
      this._roundRect(ctx, px, py, tw + 24, 24, 12);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#F3C46B';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(label, L.cx, py + 12);
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawShockwaves = function (ctx) {
    for (let i = 0; i < this.shockwaves.length; i++) {
      const s = this.shockwaves[i];
      const u = s.age / s.duration;
      const r = lerp(12, s.maxR, 1 - Math.pow(1 - u, 3));
      ctx.save();
      ctx.strokeStyle = hexToRgba(s.color, (1 - u) * 0.88);
      ctx.lineWidth = 3 * (1 - u) + 0.8;
      ctx.beginPath();
      ctx.arc(s.x, s.y, r, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawParticles = function (ctx) {
    for (let i = 0; i < this.particles.length; i++) {
      const p = this.particles[i];
      const u = p.age / p.duration;
      ctx.fillStyle = hexToRgba(p.color, (1 - u) * 0.92);
      ctx.beginPath();
      ctx.arc(p.x, p.y, p.r * (1 - u * 0.45), 0, Math.PI * 2);
      ctx.fill();
    }
  };

  GenesisWorkbench.prototype._drawOrbs = function (ctx, L, t) {
    for (let i = 0; i < this.orbs.length; i++) {
      const orb = this.orbs[i];
      const el = DATA.ELEMENT_BY_ID[orb.elementId];
      if (!el) continue;
      const isSelected = orb.uid === this.selectedOrbId;
      const isHover = orb.uid === this.hoverOrbId;
      const isDrag = this.dragging && this.dragging.orb === orb && this.dragging.moved;
      const bob = isDrag || orb.locked ? 0 : Math.sin(t * 2.4 + orb.phase) * 3.8;
      const shakeX = orb.shake > 0 ? Math.sin(orb.shake * 55) * 6 : 0;
      const ox = orb.x + shakeX;
      const oy = orb.y + bob - (isSelected ? 7 : isHover ? 4 : 0);
      const r = L.orbRadius * orb.scale * (isDrag ? 1.12 : isSelected ? 1.08 : 1.0);

      ctx.save();

      // Ground slot shadow when resting
      if (!isDrag && !orb.locked) {
        ctx.fillStyle = 'rgba(0, 0, 0, 0.38)';
        ctx.beginPath();
        ctx.ellipse(orb.x, orb.homeY + L.orbRadius * 0.95, r * 0.72, r * 0.25, 0, 0, Math.PI * 2);
        ctx.fill();
      }

      // Outer luminous aura
      const auraR = r * (el.emissive || isSelected ? 2.05 : 1.65);
      const aura = ctx.createRadialGradient(ox, oy, r * 0.3, ox, oy, auraR);
      aura.addColorStop(0, hexToRgba(el.accentColor, isSelected ? 0.56 : el.emissive ? 0.42 : 0.26));
      aura.addColorStop(1, hexToRgba(el.primaryColor, 0));
      ctx.fillStyle = aura;
      ctx.beginPath();
      ctx.arc(ox, oy, auraR, 0, Math.PI * 2);
      ctx.fill();

      // Selection / hover orbital ring
      if (isSelected || isHover || (this.dragging && this.dragging.partner === orb)) {
        ctx.strokeStyle = isSelected ? '#6DF7EF' : '#F3C46B';
        ctx.lineWidth = isSelected ? 2.2 : 1.5;
        ctx.beginPath();
        ctx.arc(ox, oy, r + 5, 0, Math.PI * 2);
        ctx.stroke();
      }

      // Crystal orb body
      const bodyGrad = ctx.createRadialGradient(ox - r * 0.32, oy - r * 0.32, r * 0.12, ox, oy, r);
      bodyGrad.addColorStop(0, '#FFFFFF');
      bodyGrad.addColorStop(0.24, el.accentColor);
      bodyGrad.addColorStop(0.76, el.primaryColor);
      bodyGrad.addColorStop(1, '#091224');
      ctx.fillStyle = bodyGrad;
      ctx.beginPath();
      ctx.arc(ox, oy, r, 0, Math.PI * 2);
      ctx.fill();

      // Faceted glass rim
      ctx.strokeStyle = hexToRgba(el.accentColor, 0.85);
      ctx.lineWidth = 1.3;
      ctx.beginPath();
      ctx.arc(ox, oy, r, 0, Math.PI * 2);
      ctx.stroke();

      // Specular highlight dot
      ctx.fillStyle = 'rgba(255, 255, 255, 0.82)';
      ctx.beginPath();
      ctx.arc(ox - r * 0.28, oy - r * 0.30, r * 0.18, 0, Math.PI * 2);
      ctx.fill();

      // Milestone / Scenery tiny top badge
      if (el.isMilestone || el.bonusWorldEffect) {
        ctx.fillStyle = el.isMilestone ? '#F3C46B' : '#6DF7EF';
        ctx.font = '700 10px -apple-system, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(el.isMilestone ? '★' : '✦', ox + r * 0.72, oy - r * 0.62);
      }

      // Crisp pill label underneath orb
      const label = this.elName(orb.elementId);
      ctx.font = '600 11.5px -apple-system, BlinkMacSystemFont, "PingFang SC", sans-serif';
      const lw = ctx.measureText(label).width;
      const pillW = lw + 14;
      const pillH = 19;
      const pillY = oy + r + 7;
      ctx.fillStyle = isSelected ? 'rgba(24, 52, 92, 0.94)' : 'rgba(9, 16, 32, 0.82)';
      ctx.strokeStyle = isSelected ? '#6DF7EF' : 'rgba(130, 182, 255, 0.34)';
      ctx.lineWidth = 1;
      this._roundRect(ctx, ox - pillW * 0.5, pillY, pillW, pillH, 9.5);
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = '#F4F8FF';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(label, ox, pillY + pillH * 0.5 + 0.5);

      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawOverlayBanners = function (ctx, L) {
    // Stage 7 Finale Poetic Caption (top-center subtle celestial glass pill)
    if (this.showFinaleBanner) {
      const msg = this.lang === 'en'
        ? '✦  The world began with nothing — until you reached out your hand.  ✦'
        : '✦  世界最初一无所有，直到你伸出了手。  ✦';
      ctx.save();
      ctx.font = '600 13px "Songti SC", "STSong", Georgia, serif';
      const tw = ctx.measureText(msg).width;
      const bw = Math.min(L.w - 28, tw + 34);
      const bx = (L.w - bw) * 0.5;
      const by = 16;
      ctx.fillStyle = 'rgba(9, 16, 32, 0.84)';
      ctx.strokeStyle = 'rgba(243, 196, 107, 0.65)';
      ctx.lineWidth = 1.2;
      this._roundRect(ctx, bx, by, bw, 32, 16);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#F7DBA0';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(msg, L.cx, by + 16.5);
      ctx.restore();
    }

    // Transient Toast notification
    if (this.statusToast) {
      const st = this.statusToast;
      const a = st.age < 0.2 ? st.age / 0.2 : st.age > st.duration - 0.5 ? (st.duration - st.age) / 0.5 : 1;
      ctx.save();
      ctx.globalAlpha = clamp(a, 0, 1);
      ctx.font = '600 12px -apple-system, BlinkMacSystemFont, "PingFang SC", sans-serif';
      const tw = ctx.measureText(st.text).width;
      const bw = Math.min(L.w - 24, tw + 28);
      const bx = (L.w - bw) * 0.5;
      const by = this.showFinaleBanner ? 56 : 16;
      ctx.fillStyle = 'rgba(11, 19, 38, 0.88)';
      ctx.strokeStyle = hexToRgba(st.color, 0.65);
      ctx.lineWidth = 1.1;
      this._roundRect(ctx, bx, by, bw, 28, 14);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#F4F8FF';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(st.text, L.cx, by + 14.5);
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._roundRect = function (ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.lineTo(x + w - r, y);
    ctx.quadraticCurveTo(x + w, y, x + w, y + r);
    ctx.lineTo(x + w, y + h - r);
    ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
    ctx.lineTo(x + r, y + h);
    ctx.quadraticCurveTo(x, y + h, x, y + h - r);
    ctx.lineTo(x, y + r);
    ctx.quadraticCurveTo(x, y, x + r, y);
    ctx.closePath();
  };

  global.GenesisWorkbench = GenesisWorkbench;
})(window);
