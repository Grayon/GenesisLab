/* Genesis Lab v2 — Tactile Frameless Ceramic & Botanical Ink Workbench (Open Warm Alabaster Canvas) */
(function (global) {
  'use strict';

  const DATA = global.GENESIS_DATA;

  function clamp(v, lo, hi) {
    return v < lo ? lo : v > hi ? hi : v;
  }

  function lerp(a, b, t) {
    return a + (b - a) * t;
  }

  function hexToRgb(hex) {
    const h = (hex || '#888888').replace('#', '');
    const n = parseInt(h, 16);
    return { r: (n >> 16) & 255, g: (n >> 8) & 255, b: n & 255 };
  }

  function rgba(hex, alpha) {
    const c = hexToRgb(hex);
    return 'rgba(' + c.r + ',' + c.g + ',' + c.b + ',' + alpha + ')';
  }

  // Harmonize vivid game hexes slightly toward rich museum ceramic glazes on warm paper
  const CERAMIC_GLAZE = {
    water: { core: '#1F5A9E', rim: '#7FB7D9', highlight: '#EBF7FF' },
    fire: { core: '#C84B31', rim: '#E5955A', highlight: '#FFF1DF' },
    earth: { core: '#8A5A3B', rim: '#C99E70', highlight: '#F7ECDC' },
    wind: { core: '#3D8C78', rim: '#95CFC0', highlight: '#EEFAF6' }
  };

  function GenesisWorkbench(canvas, audio, callbacks) {
    this.canvas = canvas;
    this.ctx = canvas.getContext('2d');
    this.audio = audio;
    this.cb = callbacks || {};
    this.lang = 'zh';
    this.nightMix = 0; // Synced from page scroll engine (0 = warm alabaster, 1 = cosmic midnight)

    this.width = 1040;
    this.height = 540;
    this.dpr = Math.min(global.devicePixelRatio || 1, 2);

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
    this.whisperCaption = null;

    this.isDemo = false;
    this.savedSession = null;
    this.demoTimers = [];
    this.demoStepLabel = '';

    this.time = 0;
    this.lastTs = 0;
    this.dragging = null;
    this.flights = [];
    this.particles = [];
    this.trailPoints = [];
    this.shockwaves = [];
    this.pillars = [];
    this.lightningBolts = [];
    this.weatherCue = null;
    this.cosmosStars = [];
    this.screenFlash = 0;

    this._initCosmosStars();
    this._bindEvents();
    this.resize();
    this.spawnInitialOrbs();
    this._emitState();
    this._draw();
    this._loop = this._loop.bind(this);
    this.rafId = global.requestAnimationFrame(this._loop);
  }

  GenesisWorkbench.prototype._initCosmosStars = function () {
    this.cosmosStars = [];
    for (let i = 0; i < 90; i++) {
      const ang = Math.random() * Math.PI * 2;
      const dist = Math.pow(Math.random(), 0.65);
      this.cosmosStars.push({
        ang: ang,
        dist: dist,
        r: 0.7 + Math.random() * 1.6,
        phase: Math.random() * Math.PI * 2,
        speed: 0.7 + Math.random() * 1.6,
        fourPoint: Math.random() < 0.3
      });
    }
  };

  GenesisWorkbench.prototype.setNightMix = function (mix) {
    this.nightMix = clamp(mix, 0, 1);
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
    const compact = w < 560;
    const cx = w * 0.5;
    const cy = compact ? h * 0.41 : h * 0.41;
    const rx = clamp(w * (compact ? 0.38 : 0.255), 118, 252);
    const ry = rx * 0.35;
    const orbRadius = clamp(w * 0.025, 18, 24);
    return { w: w, h: h, cx: cx, cy: cy, rx: rx, ry: ry, orbRadius: orbRadius, compact: compact };
  };

  GenesisWorkbench.prototype._slotPosition = function (slotIndex) {
    const L = this._getLayout();
    const count = 8;
    const order = [3, 4, 2, 5, 1, 6, 0, 7];
    const posIdx = order[slotIndex % count];
    const t = posIdx / (count - 1);
    const angle = lerp(Math.PI * 0.86, Math.PI * 0.14, t);
    const spreadX = Math.min(L.w * 0.42, L.rx * 1.56);
    const baseY = L.cy + L.ry * 1.38 + (L.compact ? 32 : 42);
    const arcLift = Math.sin(angle) * (L.compact ? 22 : 34);
    return {
      x: L.cx + Math.cos(angle) * spreadX,
      y: clamp(baseY + arcLift * 0.5, L.cy + L.ry + 28, L.h - L.orbRadius - 36)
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
        this.showWhisper(this.lang === 'en' ? 'Bench holds 8 spheres — fuse two first' : '台面已有八枚器物，请先融合两枚');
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
      scale: 0.2,
      phase: Math.random() * Math.PI * 2,
      returning: false,
      shake: 0,
      locked: false
    };
    this.orbs.push(orb);
    if (!silent) {
      this.audio.spawn();
      this._burstParticles(pos.x, pos.y, DATA.ELEMENT_BY_ID[elementId].primaryColor, 9, 55);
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
    this.showWhisper(this.lang === 'en' ? 'Returned to the empty porcelain ring' : '星盘归于空寂，静候第一滴水');
    this._emitState();
  };

  GenesisWorkbench.prototype.previewStage = function (stageIdx) {
    if (this.isDemo) this.exitDemo();
    stageIdx = clamp(stageIdx, 0, 7);
    this.worldStage = stageIdx;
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
    this._addShockwave(L.cx, L.cy, '#9A7438', L.rx * 1.35);
    this._burstParticles(L.cx, L.cy - 18, '#9A7438', 22, 110);
    this.audio.evolve(stageIdx);
    const st = DATA.WORLD_STAGES[stageIdx];
    this.showWhisper(
      this.lang === 'en'
        ? 'Stage 0' + (stageIdx + 1) + ' — ' + st.titleEn
        : '第 0' + (stageIdx + 1) + ' 幕 · ' + st.titleZh
    );
    this._emitState();
  };

  GenesisWorkbench.prototype.triggerQuickRecipe = function (aId, bId, autoInject) {
    if (this.isDemo) this.exitDemo();
    const rec = DATA.lookupRecipe(aId, bId);
    if (!rec) return;
    this.discovered.add(aId);
    this.discovered.add(bId);
    while (this.orbs.length > 6) this.orbs.shift();
    const orbA = this._createOrb(aId, true);
    const orbB = this._createOrb(bId, true);
    if (!orbA || !orbB) return;
    orbA.scale = 1.0;
    orbB.scale = 1.0;
    const self = this;
    this._launchCombine(orbA, orbB, function (resultOrb) {
      if (autoInject && resultOrb) {
        global.setTimeout(function () {
          if (!self.isDemo && self.orbs.indexOf(resultOrb) !== -1) {
            if (self.worldStage < 2 && DATA.ELEMENT_BY_ID[resultOrb.elementId].bonusWorldEffect) {
              self.worldStage = 2;
              self.discovered.add('water');
              self.discovered.add('mud');
              self.discovered.add('island');
            }
            self._launchInject(resultOrb);
          }
        }, 520);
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
        if (existing) existing.scale = 1.0;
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
        if (orbA) orbA.scale = 1.0;
      }
      if (!orbB) {
        if (this.orbs.length >= 8) {
          const idx = this.orbs.findIndex(function (o) { return o !== orbA && !o.locked; });
          if (idx >= 0) this.orbs.splice(idx, 1);
        }
        orbB = this._createOrb(r.b, true);
        if (orbB) orbB.scale = 1.0;
      }
      if (orbA && orbB) this._launchCombine(orbA, orbB);
    } else {
      this.showWhisper(this.lang === 'en' ? 'All 40 elements & 8 chapters awakened' : '四十物象与八幕创世皆已圆满');
    }
  };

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

    const sequence = [
      { kind: 'inject', id: 'water', delay: 380 },
      { kind: 'craft', a: 'water', b: 'earth', delay: 1350 },
      { kind: 'craft', a: 'mud', b: 'earth', delay: 1300 },
      { kind: 'inject', id: 'island', delay: 1100 },
      { kind: 'craft', a: 'water', b: 'fire', delay: 1350 },
      { kind: 'craft', a: 'steam', b: 'wind', delay: 1300 },
      { kind: 'craft', a: 'cloud', b: 'fire', delay: 1400 },
      { kind: 'craft', a: 'cloud', b: 'water', delay: 1450 },
      { kind: 'inject', id: 'rain', delay: 1100 },
      { kind: 'craft', a: 'earth', b: 'rain', delay: 1300 },
      { kind: 'inject', id: 'plant', delay: 1100 },
      { kind: 'craft', a: 'plant', b: 'water', delay: 1300 },
      { kind: 'inject', id: 'life', delay: 1100 },
      { kind: 'craft', a: 'life', b: 'earth', delay: 1300 },
      { kind: 'craft', a: 'human', b: 'island', delay: 1300 },
      { kind: 'inject', id: 'village', delay: 1150 },
      { kind: 'craft', a: 'fire', b: 'fire', delay: 1300 },
      { kind: 'craft', a: 'star', b: 'fire', delay: 1250 },
      { kind: 'craft', a: 'cloud', b: 'sun', delay: 1250 },
      { kind: 'inject', id: 'rainbow', delay: 1100 },
      { kind: 'craft', a: 'star', b: 'star', delay: 1250 },
      { kind: 'craft', a: 'galaxy', b: 'village', delay: 1250 },
      { kind: 'inject', id: 'cosmos', delay: 1150 }
    ];

    const self = this;
    let t = 0;
    this.demoTimers = [];
    sequence.forEach(function (step, idx) {
      t += step.delay;
      const tid = global.setTimeout(function () {
        if (!self.isDemo) return;
        self.demoStepLabel = (idx + 1) + '/' + sequence.length;
        if (step.kind === 'inject') {
          let orb = self.orbs.find(function (o) { return o.elementId === step.id && !o.locked; });
          if (!orb) {
            if (self.orbs.length >= 8) self.orbs.shift();
            orb = self._createOrb(step.id, true);
            if (orb) orb.scale = 1.0;
          }
          if (orb) self._launchInject(orb);
        } else {
          let orbA = self.orbs.find(function (o) { return o.elementId === step.a && !o.locked; });
          let orbB = self.orbs.find(function (o) { return o.elementId === step.b && !o.locked && o !== orbA; });
          if (!orbA) {
            if (self.orbs.length >= 8) self.orbs.shift();
            orbA = self._createOrb(step.a, true);
            if (orbA) orbA.scale = 1.0;
          }
          if (!orbB) {
            if (self.orbs.length >= 8) {
              const idxRm = self.orbs.findIndex(function (o) { return o !== orbA && !o.locked; });
              if (idxRm >= 0) self.orbs.splice(idxRm, 1);
            }
            orbB = self._createOrb(step.b, true);
            if (orbB) orbB.scale = 1.0;
          }
          if (orbA && orbB) self._launchCombine(orbA, orbB);
        }
        self._emitState();
      }, t);
      self.demoTimers.push(tid);
    });

    this.showWhisper(this.lang === 'en' ? '30s Guided Choreography — isolated sandbox' : '三十秒创世演绎 · 独立沙盒');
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
        const o = this._createOrb(this.savedSession.orbIds[i], true);
        if (o) o.scale = 1.0;
      }
      this.savedSession = null;
    }
    this.showWhisper(this.lang === 'en' ? 'Restored your personal bench' : '已回到你的实验台进度');
    this._emitState();
  };

  GenesisWorkbench.prototype.showWhisper = function (text) {
    this.whisperCaption = { text: text, age: 0, duration: 3.4 };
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

  // --- Pointer Events ---
  GenesisWorkbench.prototype._pointerPos = function (e) {
    const rect = this.canvas.getBoundingClientRect();
    return {
      x: (e.clientX - rect.left) * (this.width / rect.width),
      y: (e.clientY - rect.top) * (this.height / rect.height)
    };
  };

  GenesisWorkbench.prototype._hitOrb = function (x, y, excludeOrb) {
    const L = this._getLayout();
    const hitR = L.orbRadius + 12;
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
    const dx = (x - L.cx) / (L.rx * 0.96);
    const dy = (y - (L.cy - 12)) / (L.ry * 1.65);
    return dx * dx + dy * dy <= 1.0;
  };

  GenesisWorkbench.prototype._nearestPartner = function (dragOrb, x, y) {
    const L = this._getLayout();
    const magnetDist = L.orbRadius * 3.2;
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
        if (!d.moved && Math.hypot(pt.x - d.startX, pt.y - d.startY) > 6) {
          d.moved = true;
          self.selectedOrbId = d.orb.uid;
        }
        if (d.moved) {
          d.orb.x = pt.x;
          d.orb.y = pt.y;
          d.orb.returning = false;
          d.partner = self._nearestPartner(d.orb, pt.x, pt.y);
          d.overCore = !d.partner && self._isInsideCore(pt.x, pt.y);
          const el = DATA.ELEMENT_BY_ID[d.orb.elementId];
          this.trailPoints.push({ x: pt.x, y: pt.y, color: el.primaryColor, age: 0, duration: 0.45 });
        }
      } else if (!self.isDemo) {
        const hOrb = self._hitOrb(pt.x, pt.y);
        self.hoverOrbId = hOrb ? hOrb.uid : null;
        self.hoverCore = !hOrb && !!self.selectedOrbId && self._isInsideCore(pt.x, pt.y);
        c.style.cursor = hOrb ? 'grab' : self.hoverCore ? 'pointer' : 'default';
      }
    }.bind(this));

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
    global.addEventListener('resize', function () { self.resize(); });
  };

  // --- Synthesis & Injection ---
  GenesisWorkbench.prototype._launchCombine = function (orbA, orbB, onResult) {
    if (!orbA || !orbB || orbA === orbB || orbA.locked || orbB.locked) return;
    const rec = DATA.lookupRecipe(orbA.elementId, orbB.elementId);
    this.selectedOrbId = null;

    if (!rec) {
      orbA.returning = true;
      orbB.returning = true;
      orbA.shake = 0.34;
      orbB.shake = 0.34;
      this.audio.reject();
      this.showWhisper(
        this.lang === 'en'
          ? this.elName(orbA.elementId) + ' + ' + this.elName(orbB.elementId) + ' — inert pairing'
          : this.elName(orbA.elementId) + ' 与 ' + this.elName(orbB.elementId) + ' 未生感应'
      );
      this._emitState();
      return;
    }

    orbA.locked = true;
    orbB.locked = true;
    const L = this._getLayout();
    const targetX = lerp((orbA.x + orbB.x) * 0.5, L.cx, 0.38);
    const targetY = clamp(lerp((orbA.y + orbB.y) * 0.5, L.cy + L.ry * 0.45, 0.38), L.cy - 30, L.h - 70);

    this.flights.push({
      kind: 'combine',
      orbA: orbA,
      orbB: orbB,
      ax0: orbA.x, ay0: orbA.y,
      bx0: orbB.x, by0: orbB.y,
      tx: targetX, ty: targetY,
      rec: rec,
      t: 0,
      duration: 0.42,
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
      const futureStage = DATA.WORLD_STAGES.find(function (s) { return s.injectionId === orb.elementId; });
      orb.returning = true;
      orb.shake = 0.3;
      this.audio.reject();
      if (futureStage && futureStage.index <= this.worldStage) {
        this.showWhisper(this.lang === 'en' ? futureStage.titleEn + ' is already awakened' : '「' + futureStage.titleZh + '」业已呈现');
      } else if (futureStage && nextStage) {
        this.showWhisper(
          this.lang === 'en'
            ? 'Offer ' + this.elName(nextStage.injectionId) + ' to the ring first'
            : '请先将「' + this.elName(nextStage.injectionId) + '」置入星盘'
        );
      } else {
        this.showWhisper(
          this.lang === 'en'
            ? this.elName(orb.elementId) + ' is a reagent — fuse it with another sphere'
            : '「' + this.elName(orb.elementId) + '」乃调和之物，宜与他物相融'
        );
      }
      this._emitState();
      return;
    }

    if (isBonus && !isNextMilestone && this.worldStage === 0) {
      orb.returning = true;
      orb.shake = 0.3;
      this.audio.reject();
      this.showWhisper(this.lang === 'en' ? 'Awaken the first sea with Water first' : '请先置入「水」以开沧海');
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
      tx: L.cx, ty: L.cy - 12,
      isNextMilestone: isNextMilestone,
      nextStage: nextStage,
      bonusEffect: el.bonusWorldEffect,
      t: 0,
      duration: 0.46
    });
    this._emitState();
  };

  GenesisWorkbench.prototype._completeCombine = function (flight) {
    const rec = flight.rec;
    const resEl = DATA.ELEMENT_BY_ID[rec.result];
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

    const newOrb = this._createOrb(rec.result, true);
    if (newOrb) {
      newOrb.x = flight.tx;
      newOrb.y = flight.ty;
      newOrb.scale = 1.32;
      newOrb.returning = true;
      this.selectedOrbId = newOrb.uid;
    }

    this.audio.playSynthesis(resEl);
    this._triggerSynthesisVfx(resEl, flight.tx, flight.ty);

    const eq = this.elName(rec.a) + ' + ' + this.elName(rec.b) + '  →  ' + this.elName(rec.result);
    this.showWhisper(eq);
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
      this._addShockwave(L.cx, L.cy, '#9A7438', L.rx * 1.38);
      this._burstParticles(L.cx, L.cy - 16, el.primaryColor, 28, 130);
      this.pillars.push({ x: L.cx, y: L.cy, color: this.worldStage === 7 ? '#5BB5C5' : '#C89B54', age: 0, duration: 1.1 });
      if (this.worldStage === 7) {
        this.showFinaleBanner = true;
      }
      this.showWhisper(
        this.lang === 'en'
          ? 'Chapter 0' + (this.worldStage + 1) + ' — ' + flight.nextStage.titleEn
          : '第 0' + (this.worldStage + 1) + ' 幕 · ' + flight.nextStage.titleZh
      );
    } else if (flight.bonusEffect) {
      this.bonusEffects.add(flight.bonusEffect);
      this.audio.evolve(Math.min(this.worldStage + 1, 6));
      this._addShockwave(L.cx, L.cy, el.primaryColor, L.rx * 1.2);
      this._burstParticles(L.cx, L.cy - 14, el.primaryColor, 22, 105);
      const sc = el.scenery ? (this.lang === 'en' ? el.scenery.en : el.scenery.zh) : this.elName(el.id);
      this.showWhisper(this.lang === 'en' ? 'Landmark — ' + sc : '风物点亮 · ' + sc);
    }
    this._emitState();
  };

  GenesisWorkbench.prototype._triggerSynthesisVfx = function (el, x, y) {
    const vfx = el.vfx || { tier: 'subtle', weather: null };
    if (vfx.tier === 'subtle') {
      this._addShockwave(x, y, el.primaryColor, 72);
      this._burstParticles(x, y, el.primaryColor, 14, 88);
    } else if (vfx.tier === 'iconic') {
      this._addShockwave(x, y, '#9A7438', 124);
      this._burstParticles(x, y, el.primaryColor, 22, 125);
      this.pillars.push({ x: x, y: y, color: '#C89B54', age: 0, duration: 0.88 });
    } else {
      this._addShockwave(x, y, el.primaryColor, 155);
      this._burstParticles(x, y, el.primaryColor, 26, 145);
      this.pillars.push({ x: x, y: y, color: el.primaryColor, age: 0, duration: 0.96 });
      if (vfx.weather === 'lightning' || vfx.weather === 'storm') {
        this._spawnLightningStrike(x, y);
        this.screenFlash = 0.35;
        this.weatherCue = { type: vfx.weather, age: 0, duration: 3.0 };
      } else if (vfx.weather) {
        this.weatherCue = { type: vfx.weather, age: 0, duration: 3.4 };
      }
    }
  };

  GenesisWorkbench.prototype._spawnLightningStrike = function (tx, ty) {
    const startX = tx + (Math.random() - 0.5) * 80;
    const startY = 8;
    const segs = 18;
    const pts = [{ x: startX, y: startY }];
    for (let i = 1; i < segs; i++) {
      const t = i / segs;
      const jitter = (1 - Math.abs(t - 0.5) * 1.4) * 30;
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
        cx += dir * (12 + Math.random() * 18);
        cy += 15 + Math.random() * 20;
        bPts.push({ x: cx, y: cy });
      }
      branches.push(bPts);
    }
    this.lightningBolts.push({ pts: pts, branches: branches, age: 0, duration: 0.65 });
  };

  GenesisWorkbench.prototype._addShockwave = function (x, y, color, maxR) {
    this.shockwaves.push({ x: x, y: y, color: color, maxR: maxR, age: 0, duration: 0.68 });
  };

  GenesisWorkbench.prototype._burstParticles = function (x, y, color, count, speed) {
    for (let i = 0; i < count; i++) {
      const ang = Math.random() * Math.PI * 2;
      const sp = (0.3 + Math.random() * 0.8) * speed;
      this.particles.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * sp,
        vy: Math.sin(ang) * sp - 14,
        r: 1.4 + Math.random() * 2.4,
        color: color,
        age: 0,
        duration: 0.5 + Math.random() * 0.55
      });
    }
  };

  // --- Loop ---
  GenesisWorkbench.prototype._loop = function (ts) {
    const dt = this.lastTs ? Math.min((ts - this.lastTs) / 1000, 0.05) : 0.016;
    this.lastTs = ts;
    this.time += dt;
    this._update(dt);
    this._draw();
    this.rafId = global.requestAnimationFrame(this._loop);
  };

  GenesisWorkbench.prototype._update = function (dt) {
    this.displayStage = lerp(this.displayStage, this.worldStage, Math.min(1, dt * 4.2));
    if (this.screenFlash > 0) this.screenFlash = Math.max(0, this.screenFlash - dt * 1.8);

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

    for (let i = this.flights.length - 1; i >= 0; i--) {
      const f = this.flights[i];
      f.t += dt / f.duration;
      const u = clamp(f.t, 0, 1);
      const ease = u * u * (3 - 2 * u);
      const lift = Math.sin(u * Math.PI) * 48;
      f.orbA.x = lerp(f.ax0, f.tx, ease);
      f.orbA.y = lerp(f.ay0, f.ty, ease) - lift;
      this.trailPoints.push({
        x: f.orbA.x,
        y: f.orbA.y,
        color: DATA.ELEMENT_BY_ID[f.orbA.elementId].primaryColor,
        age: 0,
        duration: 0.42
      });
      if (f.kind === 'combine' && f.orbB) {
        f.orbB.x = lerp(f.bx0, f.tx, ease);
        f.orbB.y = lerp(f.by0, f.ty, ease) - lift;
        this.trailPoints.push({
          x: f.orbB.x,
          y: f.orbB.y,
          color: DATA.ELEMENT_BY_ID[f.orbB.elementId].primaryColor,
          age: 0,
          duration: 0.42
        });
      }
      if (f.t >= 1) {
        this.flights.splice(i, 1);
        if (f.kind === 'combine') this._completeCombine(f);
        else this._completeInject(f);
      }
    }

    for (let i = this.trailPoints.length - 1; i >= 0; i--) {
      const tp = this.trailPoints[i];
      tp.age += dt;
      if (tp.age >= tp.duration) this.trailPoints.splice(i, 1);
    }

    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i];
      p.age += dt;
      if (p.age >= p.duration) {
        this.particles.splice(i, 1);
        continue;
      }
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.vx *= 0.95;
      p.vy *= 0.95;
    }

    for (let i = this.shockwaves.length - 1; i >= 0; i--) {
      const s = this.shockwaves[i];
      s.age += dt;
      if (s.age >= s.duration) this.shockwaves.splice(i, 1);
    }

    for (let i = this.pillars.length - 1; i >= 0; i--) {
      const pl = this.pillars[i];
      pl.age += dt;
      if (pl.age >= pl.duration) this.pillars.splice(i, 1);
    }

    for (let i = this.lightningBolts.length - 1; i >= 0; i--) {
      const b = this.lightningBolts[i];
      b.age += dt;
      if (b.age >= b.duration) this.lightningBolts.splice(i, 1);
    }

    if (this.weatherCue) {
      this.weatherCue.age += dt;
      if (this.weatherCue.age >= this.weatherCue.duration) this.weatherCue = null;
    }

    if (this.whisperCaption) {
      this.whisperCaption.age += dt;
      if (this.whisperCaption.age >= this.whisperCaption.duration) this.whisperCaption = null;
    }
  };

  GenesisWorkbench.prototype._draw = function () {
    const ctx = this.ctx;
    const L = this._getLayout();
    const t = this.time;
    const cosmosMix = clamp((this.displayStage - 6), 0, 1);
    const darkTheme = Math.max(this.nightMix, cosmosMix * 0.75);

    ctx.save();
    ctx.scale(this.dpr, this.dpr);
    // Completely frameless transparent canvas! Melts directly into page --bg
    ctx.clearRect(0, 0, L.w, L.h);

    // Stage 7 Soft Radial Celestial Halo (no hard box edges — melts to alpha 0!)
    if (cosmosMix > 0.02 || this.bonusEffects.has('galaxy_orbit')) {
      const haloA = Math.max(cosmosMix * 0.92, this.bonusEffects.has('galaxy_orbit') ? 0.25 : 0);
      const maxR = Math.min(L.w * 0.48, L.rx * 1.85);
      const cg = ctx.createRadialGradient(L.cx, L.cy - 18, 12, L.cx, L.cy - 18, maxR);
      cg.addColorStop(0, 'rgba(13, 21, 44, ' + haloA + ')');
      cg.addColorStop(0.62, 'rgba(16, 24, 46, ' + (haloA * 0.72) + ')');
      cg.addColorStop(1, 'rgba(16, 24, 46, 0)');
      ctx.fillStyle = cg;
      ctx.beginPath();
      ctx.arc(L.cx, L.cy - 18, maxR, 0, Math.PI * 2);
      ctx.fill();

      for (let i = 0; i < this.cosmosStars.length; i++) {
        const st = this.cosmosStars[i];
        const sr = st.dist * maxR * 0.92;
        const sx = L.cx + Math.cos(st.ang + t * 0.03) * sr;
        const sy = (L.cy - 18) + Math.sin(st.ang + t * 0.03) * sr * 0.72;
        const tw = 0.4 + 0.6 * Math.sin(t * st.speed + st.phase);
        ctx.fillStyle = 'rgba(245, 224, 174, ' + (tw * haloA * (1 - st.dist * 0.55)) + ')';
        if (st.fourPoint) {
          const z = st.r * 2.1;
          ctx.beginPath();
          ctx.moveTo(sx, sy - z);
          ctx.quadraticCurveTo(sx, sy, sx + z, sy);
          ctx.quadraticCurveTo(sx, sy, sx, sy + z);
          ctx.quadraticCurveTo(sx, sy, sx - z, sy);
          ctx.quadraticCurveTo(sx, sy, sx, sy - z);
          ctx.fill();
        } else {
          ctx.beginPath();
          ctx.arc(sx, sy, st.r, 0, Math.PI * 2);
          ctx.fill();
        }
      }
    }

    // 1. Hairline Architectural Astrolabe Compass
    this._drawHairlineAstrolabe(ctx, L, t, darkTheme);

    // 2. Sky Landmarks (Mineral Watercolor Rainbow, Sun, Moon)
    this._drawSkyLandmarks(ctx, L, t, darkTheme);

    // 3. Hand-Turned Travertine / Porcelain Platter Pedestal
    this._drawCeramicPlatter(ctx, L, t, darkTheme, cosmosMix);

    // 4. Evolving Ceramic & Botanical Micro-World
    this._drawMicroWorld(ctx, L, t, cosmosMix, darkTheme);

    // 5. Front Brass Armillary Meridian Arc
    this._drawFrontArmillaryArc(ctx, L, t);

    // 6. VFX, Ink Trails, Lightning, Particles
    this._drawPillars(ctx);
    this._drawWeatherCue(ctx, L, t, darkTheme);
    this._drawLightningBolts(ctx);
    this._drawTrailPoints(ctx);
    this._drawMagneticInkArc(ctx, L, t, darkTheme);
    this._drawShockwaves(ctx);
    this._drawParticles(ctx);

    // 7. Tactile Glazed Ceramic / Glass Orbs with Soft Ambient Drop Shadows
    this._drawCeramicOrbs(ctx, L, t, darkTheme);

    if (this.screenFlash > 0.01) {
      ctx.fillStyle = 'rgba(255, 250, 240, ' + (this.screenFlash * 0.38) + ')';
      ctx.fillRect(0, 0, L.w, L.h);
    }

    // 8. Whisper-Quiet Floating Serif Inscription (no boxed toast!)
    this._drawWhisperInscription(ctx, L, darkTheme, cosmosMix);

    ctx.restore();
  };

  GenesisWorkbench.prototype._drawHairlineAstrolabe = function (ctx, L, t, darkTheme) {
    const inkRgba = darkTheme > 0.5 ? 'rgba(242, 237, 228, ' : 'rgba(23, 22, 20, ';
    const brassRgba = 'rgba(154, 116, 56, ';

    ctx.save();
    ctx.translate(L.cx, L.cy - 14);
    const outerR = L.rx * 1.15;

    // Fine architectural outer ring
    ctx.strokeStyle = inkRgba + '0.13)';
    ctx.lineWidth = 0.8;
    ctx.beginPath();
    ctx.arc(0, 0, outerR, 0, Math.PI * 2);
    ctx.stroke();

    // Inner dashed brass meridian
    ctx.strokeStyle = brassRgba + '0.28)';
    ctx.lineWidth = 0.8;
    ctx.setLineDash([2, 6]);
    ctx.beginPath();
    ctx.arc(0, 0, outerR * 1.07, 0, Math.PI * 2);
    ctx.stroke();
    ctx.setLineDash([]);

    // Crosshairs
    ctx.strokeStyle = inkRgba + '0.07)';
    ctx.lineWidth = 0.6;
    ctx.beginPath();
    ctx.moveTo(-outerR * 1.16, 0);
    ctx.lineTo(-outerR * 0.96, 0);
    ctx.moveTo(outerR * 0.96, 0);
    ctx.lineTo(outerR * 1.16, 0);
    ctx.moveTo(0, -outerR * 1.14);
    ctx.lineTo(0, -outerR * 0.96);
    ctx.stroke();

    // Slowly rotating 48-tick vernier scale
    ctx.rotate(t * 0.04);
    for (let i = 0; i < 48; i++) {
      const a = (i / 48) * Math.PI * 2;
      const major = i % 12 === 0;
      const mid = i % 4 === 0;
      const len = major ? 9 : mid ? 5 : 2.5;
      ctx.strokeStyle = major ? brassRgba + '0.55)' : inkRgba + '0.14)';
      ctx.lineWidth = major ? 1.0 : 0.65;
      ctx.beginPath();
      ctx.moveTo(Math.cos(a) * (outerR - len), Math.sin(a) * (outerR - len));
      ctx.lineTo(Math.cos(a) * outerR, Math.sin(a) * outerR);
      ctx.stroke();
    }
    ctx.restore();

    // Back half of tilted brass armillary orbit
    ctx.save();
    ctx.translate(L.cx, L.cy - 18);
    ctx.rotate(-0.20);
    ctx.strokeStyle = 'rgba(154, 116, 56, 0.36)';
    ctx.lineWidth = 1.0;
    ctx.beginPath();
    ctx.ellipse(0, 0, L.rx * 1.28, L.ry * 0.84, 0, Math.PI, Math.PI * 2);
    ctx.stroke();
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawSkyLandmarks = function (ctx, L, t, darkTheme) {
    // Mineral Pigment 7-Band Rainbow Arch
    const showRainbow = this.bonusEffects.has('rainbow_arch') || (this.weatherCue && this.weatherCue.type === 'rainbow');
    if (showRainbow) {
      const alpha = this.bonusEffects.has('rainbow_arch')
        ? 0.68
        : Math.sin(clamp(this.weatherCue.age / this.weatherCue.duration, 0, 1) * Math.PI) * 0.78;
      const pigments = ['#C84B31', '#D97F43', '#DFB65B', '#589C7E', '#3A7CA5', '#495E9C', '#865B96'];
      ctx.save();
      ctx.globalAlpha = alpha;
      const baseR = L.rx * 0.88;
      for (let i = 0; i < pigments.length; i++) {
        ctx.strokeStyle = pigments[i];
        ctx.lineWidth = 3.2;
        ctx.beginPath();
        ctx.arc(L.cx, L.cy + 8, baseR - i * 3.6, Math.PI * 1.08, Math.PI * 1.92);
        ctx.stroke();
      }
      ctx.restore();
    }

    // Gold-Leaf Solar Disc
    if (this.bonusEffects.has('sun_halo') || (this.weatherCue && this.weatherCue.type === 'sunburst')) {
      const sx = L.cx - L.rx * 0.72;
      const sy = L.cy - L.ry * 2.18;
      const sg = ctx.createRadialGradient(sx, sy, 3, sx, sy, 38);
      sg.addColorStop(0, 'rgba(230, 178, 86, 0.65)');
      sg.addColorStop(1, 'rgba(230, 178, 86, 0)');
      ctx.fillStyle = sg;
      ctx.beginPath();
      ctx.arc(sx, sy, 38, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#D99B38';
      ctx.beginPath();
      ctx.arc(sx, sy, 10.5, 0, Math.PI * 2);
      ctx.fill();
    }

    // Silver-Porcelain Crescent Moon
    if (this.bonusEffects.has('moon_reflection')) {
      const mx = L.cx + L.rx * 0.74;
      const my = L.cy - L.ry * 2.12;
      ctx.save();
      ctx.fillStyle = darkTheme > 0.4 ? '#EAE4D7' : '#8C857A';
      ctx.beginPath();
      ctx.arc(mx, my, 10.5, 0, Math.PI * 2);
      ctx.fill();
      ctx.globalCompositeOperation = 'destination-out';
      ctx.beginPath();
      ctx.arc(mx + 4.5, my - 2.5, 9, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawCeramicPlatter = function (ctx, L, t, darkTheme, cosmosMix) {
    const coreHighlight = (this.dragging && this.dragging.overCore) || this.hoverCore;
    const nightPlatter = Math.max(darkTheme * 0.85, cosmosMix * 0.9);

    ctx.save();
    // Soft museum drop shadow on warm alabaster surface
    const sh = ctx.createRadialGradient(L.cx, L.cy + 22, L.rx * 0.15, L.cx, L.cy + 24, L.rx * 1.18);
    sh.addColorStop(0, nightPlatter > 0.5 ? 'rgba(0, 0, 0, 0.55)' : 'rgba(38, 32, 24, 0.14)');
    sh.addColorStop(0.65, nightPlatter > 0.5 ? 'rgba(0, 0, 0, 0.22)' : 'rgba(38, 32, 24, 0.05)');
    sh.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = sh;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy + 24, L.rx * 1.18, L.ry * 1.18, 0, 0, Math.PI * 2);
    ctx.fill();

    // Stoneware platter thickness bevel
    ctx.fillStyle = nightPlatter > 0.5 ? '#161B29' : '#D5CCB9';
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy + 11, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.fill();

    // Platter upper surface (warm travertine / porcelain in daylight, obsidian-slate in cosmic finale)
    const topGrad = ctx.createRadialGradient(L.cx - L.rx * 0.2, L.cy - 10, 10, L.cx, L.cy, L.rx);
    if (nightPlatter > 0.5) {
      topGrad.addColorStop(0, '#1F283D');
      topGrad.addColorStop(1, '#121726');
    } else {
      topGrad.addColorStop(0, '#FAF7F0');
      topGrad.addColorStop(0.75, '#EAE3D3');
      topGrad.addColorStop(1, '#DFD6C3');
    }
    ctx.fillStyle = topGrad;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.fill();

    // Muted brass outer & inner inlay hairlines
    ctx.strokeStyle = coreHighlight ? '#C84B31' : 'rgba(154, 116, 56, 0.72)';
    ctx.lineWidth = coreHighlight ? 1.8 : 1.15;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx, L.ry, 0, 0, Math.PI * 2);
    ctx.stroke();

    ctx.strokeStyle = 'rgba(154, 116, 56, 0.35)';
    ctx.lineWidth = 0.8;
    ctx.beginPath();
    ctx.ellipse(L.cx, L.cy, L.rx * 0.87, L.ry * 0.85, 0, 0, Math.PI * 2);
    ctx.stroke();

    // 8 tiny brass diamond compass inlays
    for (let i = 0; i < 8; i++) {
      const a = (i / 8) * Math.PI * 2 + 0.19;
      const dx = L.cx + Math.cos(a) * L.rx * 0.935;
      const dy = L.cy + Math.sin(a) * L.ry * 0.92;
      ctx.fillStyle = i % 2 === 0 ? '#9A7438' : '#C84B31';
      ctx.beginPath();
      ctx.moveTo(dx, dy - 2.6);
      ctx.lineTo(dx + 3.8, dy);
      ctx.lineTo(dx, dy + 2.6);
      ctx.lineTo(dx - 3.8, dy);
      ctx.closePath();
      ctx.fill();
    }
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawMicroWorld = function (ctx, L, t, cosmosMix, darkTheme) {
    const s = this.displayStage;
    const seaRx = L.rx * 0.82;
    const seaRy = L.ry * 0.80;

    // Stage 0: Sacred Brass Geometry & Floating Celadon Seed
    if (s < 0.95) {
      const voidA = clamp(1 - s, 0, 1);
      ctx.save();
      ctx.globalAlpha = voidA;
      ctx.strokeStyle = 'rgba(154, 116, 56, 0.36)';
      ctx.lineWidth = 0.85;
      for (let k = 0; k < 6; k++) {
        const a = t * 0.2 + (k / 6) * Math.PI * 2;
        const a2 = a + (Math.PI * 2) / 3;
        ctx.beginPath();
        ctx.moveTo(L.cx + Math.cos(a) * seaRx * 0.56, L.cy + Math.sin(a) * seaRy * 0.56);
        ctx.lineTo(L.cx + Math.cos(a2) * seaRx * 0.56, L.cy + Math.sin(a2) * seaRy * 0.56);
        ctx.stroke();
      }
      const seedY = L.cy - 28 + Math.sin(t * 2.0) * 4;
      // Soft shadow on porcelain
      ctx.fillStyle = 'rgba(23, 22, 20, 0.10)';
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy, 10, 3.8, 0, 0, Math.PI * 2);
      ctx.fill();
      // Floating celadon-brass polyhedron seed
      ctx.fillStyle = '#4B8F8C';
      ctx.beginPath();
      ctx.moveTo(L.cx, seedY - 12);
      ctx.lineTo(L.cx + 8, seedY);
      ctx.lineTo(L.cx, seedY + 12);
      ctx.lineTo(L.cx - 8, seedY);
      ctx.closePath();
      ctx.fill();
      ctx.strokeStyle = '#9A7438';
      ctx.lineWidth = 0.8;
      ctx.stroke();
      ctx.restore();
    }

    // Stage 1+: Kiln-Cobalt & Celadon Glazed Sea
    if (s > 0.05) {
      const seaA = clamp(s, 0, 1);
      ctx.save();
      ctx.globalAlpha = seaA;
      const og = ctx.createRadialGradient(L.cx - seaRx * 0.18, L.cy - seaRy * 0.2, 8, L.cx, L.cy, seaRx);
      og.addColorStop(0, '#7AC2C4');
      og.addColorStop(0.55, '#2E729D');
      og.addColorStop(1, '#1C4973');
      ctx.fillStyle = og;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy, seaRx, seaRy, 0, 0, Math.PI * 2);
      ctx.fill();

      const waveCount = this.bonusEffects.has('ocean_waves') ? 4 : 2;
      for (let w = 0; w < waveCount; w++) {
        const phase = (t * 0.35 + w / waveCount) % 1;
        ctx.strokeStyle = 'rgba(244, 240, 232, ' + ((1 - phase) * 0.44) + ')';
        ctx.lineWidth = 1.0;
        ctx.beginPath();
        ctx.ellipse(L.cx, L.cy, seaRx * (0.28 + phase * 0.68), seaRy * (0.28 + phase * 0.68), 0, 0, Math.PI * 2);
        ctx.stroke();
      }

      if (this.bonusEffects.has('fish_school')) {
        for (let f = 0; f < 5; f++) {
          const fa = t * 1.05 + f * 0.36;
          const fx = L.cx + Math.cos(fa) * seaRx * 0.74;
          const fy = L.cy + Math.sin(fa) * seaRy * 0.74;
          ctx.fillStyle = '#F2C98A';
          ctx.beginPath();
          ctx.ellipse(fx, fy, 3.6, 1.5, fa + Math.PI * 0.5, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    }

    // Stage 2+: Stoneware Faceted Mountain Island
    if (s > 1.05) {
      const isleT = clamp(s - 1, 0, 1);
      const greenT = clamp(s - 3, 0, 1);
      ctx.save();
      ctx.globalAlpha = isleT;
      const liftY = (1 - isleT) * 24;

      // Travertine sand shore
      ctx.fillStyle = '#DFC699';
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy - 2 + liftY, seaRx * 0.68, seaRy * 0.64, 0, 0, Math.PI * 2);
      ctx.fill();

      // Botanical moss / stoneware island base
      const domeLight = greenT > 0.35 ? '#4C8565' : '#857E73';
      const domeShade = greenT > 0.35 ? '#2F5C45' : '#5E584F';
      const dg = ctx.createLinearGradient(L.cx - seaRx * 0.6, L.cy - 26, L.cx + seaRx * 0.6, L.cy + 18);
      dg.addColorStop(0, domeLight);
      dg.addColorStop(1, domeShade);
      ctx.fillStyle = dg;
      ctx.beginPath();
      ctx.ellipse(L.cx, L.cy - 6 + liftY, seaRx * 0.62, seaRy * 0.55, 0, 0, Math.PI * 2);
      ctx.fill();

      const pkH = (L.compact ? 54 : 74) * isleT;
      // Shaded east facet
      ctx.fillStyle = '#57534C';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.34, L.cy - 8 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.22, L.cy - 8 + liftY);
      ctx.closePath();
      ctx.fill();

      // Sunlit west stoneware facet
      ctx.fillStyle = '#7E786E';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.34, L.cy - 8 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx - seaRx * 0.02, L.cy - 8 + liftY);
      ctx.closePath();
      ctx.fill();

      // Unglazed white porcelain snow cap
      ctx.fillStyle = '#F7F4EE';
      ctx.beginPath();
      ctx.moveTo(L.cx - seaRx * 0.145, L.cy - 12 - pkH * 0.66 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.05, L.cy - 12 - pkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.04, L.cy - 12 - pkH * 0.65 + liftY);
      ctx.lineTo(L.cx - seaRx * 0.04, L.cy - 12 - pkH * 0.55 + liftY);
      ctx.closePath();
      ctx.fill();

      // Secondary peak / Terracotta Volcano
      const rpkH = pkH * 0.68;
      ctx.fillStyle = this.bonusEffects.has('volcano_embers') ? '#6E3B30' : '#635E56';
      ctx.beginPath();
      ctx.moveTo(L.cx + seaRx * 0.02, L.cy - 6 + liftY);
      ctx.lineTo(L.cx + seaRx * 0.24, L.cy - 10 - rpkH + liftY);
      ctx.lineTo(L.cx + seaRx * 0.44, L.cy - 6 + liftY);
      ctx.closePath();
      ctx.fill();

      if (this.bonusEffects.has('volcano_embers')) {
        const vx = L.cx + seaRx * 0.24;
        const vy = L.cy - 10 - rpkH + liftY;
        for (let e = 0; e < 5; e++) {
          const et = (t * 0.75 + e * 0.2) % 1;
          ctx.fillStyle = 'rgba(200, 75, 49, ' + (1 - et) + ')';
          ctx.beginPath();
          ctx.arc(vx + Math.sin(t * 3.5 + e) * 6, vy - et * 28, 2.0, 0, Math.PI * 2);
          ctx.fill();
        }
      } else {
        ctx.fillStyle = '#F3EFE7';
        ctx.beginPath();
        ctx.moveTo(L.cx + seaRx * 0.16, L.cy - 10 - rpkH * 0.68 + liftY);
        ctx.lineTo(L.cx + seaRx * 0.24, L.cy - 10 - rpkH + liftY);
        ctx.lineTo(L.cx + seaRx * 0.31, L.cy - 10 - rpkH * 0.68 + liftY);
        ctx.closePath();
        ctx.fill();
      }

      if (s >= 2.6) {
        ctx.strokeStyle = '#73BCC4';
        ctx.lineWidth = 3.2;
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(L.cx - seaRx * 0.03, L.cy - 20 + liftY);
        ctx.quadraticCurveTo(L.cx - seaRx * 0.16, L.cy - 2 + liftY, L.cx - seaRx * 0.22, L.cy + seaRy * 0.34 + liftY);
        ctx.stroke();
      }

      if (this.bonusEffects.has('crystal_cluster')) {
        const cxp = L.cx - seaRx * 0.36;
        const cyp = L.cy - 4 + liftY;
        ctx.fillStyle = '#8F5B9C';
        ctx.beginPath();
        ctx.moveTo(cxp - 5, cyp);
        ctx.lineTo(cxp - 1, cyp - 18);
        ctx.lineTo(cxp + 4, cyp);
        ctx.closePath();
        ctx.fill();
      }
      ctx.restore();
    }

    // Stage 4+: Botanical Cypress & Pine Grove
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
        const sway = Math.sin(t * 1.8 + i) * 1.2;
        const th = 18 * tr.sc * fA;
        ctx.fillStyle = '#5C4433';
        ctx.fillRect(tx - 1.2, ty - 4, 2.4, 5);
        ctx.fillStyle = i % 2 === 0 ? '#28523E' : '#3A6E53';
        ctx.beginPath();
        ctx.moveTo(tx - 6.5 * tr.sc, ty - 3);
        ctx.lineTo(tx + sway, ty - 3 - th);
        ctx.lineTo(tx + 6.5 * tr.sc, ty - 3);
        ctx.closePath();
        ctx.fill();
      }
      if (this.bonusEffects.has('flower_meadow')) {
        const fl = [[-0.28, 0.14, '#C84B31'], [-0.18, 0.22, '#D99B38'], [0.05, 0.18, '#C86D7C'], [0.21, 0.20, '#DFB65B']];
        for (let i = 0; i < fl.length; i++) {
          ctx.fillStyle = fl[i][2];
          ctx.beginPath();
          ctx.arc(L.cx + fl[i][0] * seaRx, L.cy + fl[i][1] * seaRy, 2.4, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    }

    // Stage 5+: Spirit Stag & Ink-Stroke Seabirds
    if (s > 4.05) {
      const lA = clamp(s - 4, 0, 1);
      ctx.save();
      ctx.globalAlpha = lA;
      const deerX = L.cx - seaRx * 0.29 + Math.sin(t * 1.3) * 4.5;
      const deerY = L.cy + seaRy * 0.04 - Math.abs(Math.sin(t * 2.6)) * 3;
      ctx.fillStyle = '#F7F2E7';
      ctx.beginPath();
      ctx.ellipse(deerX, deerY, 5, 2.8, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.beginPath();
      ctx.arc(deerX + 4, deerY - 4.5, 2.2, 0, Math.PI * 2);
      ctx.fill();

      for (let b = 0; b < 3; b++) {
        const ba = t * 0.85 + b * 2.1;
        const bx = L.cx + Math.cos(ba) * seaRx * 0.56;
        const by = L.cy - (L.compact ? 46 : 62) + Math.sin(ba * 2) * 9;
        const flap = Math.sin(t * 7 + b) * 3;
        ctx.strokeStyle = darkTheme > 0.45 || cosmosMix > 0.3 ? '#F2EDE4' : '#3A3630';
        ctx.lineWidth = 1.2;
        ctx.beginPath();
        ctx.moveTo(bx - 4.5, by + flap);
        ctx.quadraticCurveTo(bx - 2, by - 2.5, bx, by);
        ctx.quadraticCurveTo(bx + 2, by - 2.5, bx + 4.5, by + flap);
        ctx.stroke();
      }
      ctx.restore();
    }

    // Stage 6+: Terracotta-Roofed Cottages & Coastal Lighthouse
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
        ctx.fillStyle = '#F2EBE0';
        ctx.fillRect(hx - 5.5, hy - 8.5, 11, 8.5);
        ctx.fillStyle = '#C84B31';
        ctx.beginPath();
        ctx.moveTo(hx - 7.5, hy - 8.5);
        ctx.lineTo(hx, hy - 15);
        ctx.lineTo(hx + 7.5, hy - 8.5);
        ctx.closePath();
        ctx.fill();
        ctx.fillStyle = '#F2B857';
        ctx.fillRect(hx - 1.8, hy - 5.5, 3.6, 3.6);
      }

      if (this.bonusEffects.has('city_skyline')) {
        const bx = L.cx - seaRx * 0.04;
        const by = L.cy + seaRy * 0.05;
        ctx.fillStyle = '#D8CFC0';
        ctx.fillRect(bx - 4.5, by - 20, 8.5, 20);
      }

      // Coastal Lighthouse
      const lx = L.cx + seaRx * 0.47;
      const ly = L.cy - seaRy * 0.04;
      ctx.fillStyle = '#F7F3EB';
      ctx.beginPath();
      ctx.moveTo(lx - 4.5, ly);
      ctx.lineTo(lx - 2.8, ly - 26);
      ctx.lineTo(lx + 2.8, ly - 26);
      ctx.lineTo(lx + 4.5, ly);
      ctx.closePath();
      ctx.fill();
      ctx.fillStyle = '#C84B31';
      ctx.fillRect(lx - 3.8, ly - 17, 7.6, 4.5);
      ctx.fillRect(lx - 3.2, ly - 26, 6.4, 3.5);

      const lanternY = ly - 28;
      const sweepAngle = Math.sin(t * 0.95) * 0.5;
      ctx.save();
      ctx.translate(lx, lanternY);
      ctx.rotate(sweepAngle);
      const beamGrad = ctx.createLinearGradient(0, 0, 68, 0);
      beamGrad.addColorStop(0, 'rgba(226, 178, 88, 0.36)');
      beamGrad.addColorStop(1, 'rgba(226, 178, 88, 0)');
      ctx.fillStyle = beamGrad;
      ctx.beginPath();
      ctx.moveTo(0, 0);
      ctx.lineTo(68, -12);
      ctx.lineTo(68, 12);
      ctx.closePath();
      ctx.fill();
      ctx.restore();

      ctx.fillStyle = '#F5C76B';
      ctx.beginPath();
      ctx.arc(lx, lanternY, 3.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // Stage 3+ Porcelain Clouds & Fine Rain
    if (s > 2.05) {
      const cloudA = clamp(s - 2, 0, 1) * (cosmosMix > 0.5 ? 0.35 : 0.85);
      ctx.save();
      ctx.globalAlpha = cloudA;
      const c1x = L.cx - seaRx * 0.35 + Math.sin(t * 0.4) * 12;
      const c1y = L.cy - (L.compact ? 60 : 84);
      this._drawPorcelainCloud(ctx, c1x, c1y, 1.0);
      const c2x = L.cx + seaRx * 0.34 + Math.cos(t * 0.35) * 10;
      const c2y = L.cy - (L.compact ? 52 : 72);
      this._drawPorcelainCloud(ctx, c2x, c2y, 0.8);

      if (s > 2.4 && s < 4.2) {
        ctx.strokeStyle = 'rgba(46, 114, 157, 0.38)';
        ctx.lineWidth = 0.9;
        for (let r = 0; r < 12; r++) {
          const rxp = L.cx + (r - 5.5) * 14;
          const ryp = c1y + 12 + ((t * 95 + r * 27) % 64);
          ctx.beginPath();
          ctx.moveTo(rxp, ryp);
          ctx.lineTo(rxp - 2, ryp + 7);
          ctx.stroke();
        }
      }
      ctx.restore();
    }

    // Stage 7: Meridian Starlight Axis
    if (cosmosMix > 0.05) {
      ctx.save();
      ctx.globalAlpha = cosmosMix;
      const beamX = L.cx - seaRx * 0.04;
      const bg = ctx.createLinearGradient(beamX - 8, 0, beamX + 8, 0);
      bg.addColorStop(0, 'rgba(154, 213, 202, 0)');
      bg.addColorStop(0.5, 'rgba(195, 236, 228, 0.58)');
      bg.addColorStop(1, 'rgba(154, 213, 202, 0)');
      ctx.fillStyle = bg;
      ctx.fillRect(beamX - 8, 12, 16, L.cy - 24);

      ctx.strokeStyle = 'rgba(217, 178, 106, 0.82)';
      ctx.lineWidth = 1.1;
      ctx.beginPath();
      ctx.ellipse(beamX, L.cy - (L.compact ? 88 : 118), 20, 5.5, 0, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawPorcelainCloud = function (ctx, x, y, sc) {
    ctx.fillStyle = 'rgba(255, 252, 246, 0.92)';
    ctx.beginPath();
    ctx.arc(x - 13 * sc, y + 3 * sc, 9 * sc, 0, Math.PI * 2);
    ctx.arc(x, y - 2 * sc, 12 * sc, 0, Math.PI * 2);
    ctx.arc(x + 14 * sc, y + 3 * sc, 8.5 * sc, 0, Math.PI * 2);
    ctx.fill();
  };

  GenesisWorkbench.prototype._drawFrontArmillaryArc = function (ctx, L, t) {
    ctx.save();
    ctx.translate(L.cx, L.cy - 18);
    ctx.rotate(-0.20);
    ctx.strokeStyle = 'rgba(154, 116, 56, 0.52)';
    ctx.lineWidth = 1.15;
    ctx.beginPath();
    ctx.ellipse(0, 0, L.rx * 1.28, L.ry * 0.84, 0, 0, Math.PI);
    ctx.stroke();

    const a = (t * 0.48) % (Math.PI * 2);
    ctx.fillStyle = '#C89B54';
    ctx.beginPath();
    ctx.arc(Math.cos(a) * L.rx * 1.28, Math.sin(a) * L.ry * 0.84, 2.5, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawPillars = function (ctx) {
    for (let i = 0; i < this.pillars.length; i++) {
      const pl = this.pillars[i];
      const u = pl.age / pl.duration;
      const a = Math.sin(u * Math.PI) * 0.46;
      const w = 14 + (1 - u) * 16;
      const grad = ctx.createLinearGradient(pl.x - w, 0, pl.x + w, 0);
      grad.addColorStop(0, rgba(pl.color, 0));
      grad.addColorStop(0.5, rgba(pl.color, a));
      grad.addColorStop(1, rgba(pl.color, 0));
      ctx.fillStyle = grad;
      ctx.fillRect(pl.x - w, 16, w * 2, pl.y);
    }
  };

  GenesisWorkbench.prototype._drawWeatherCue = function (ctx, L, t, darkTheme) {
    if (!this.weatherCue) return;
    const w = this.weatherCue;
    const fade = Math.sin(clamp(w.age / w.duration, 0, 1) * Math.PI);
    ctx.save();
    ctx.globalAlpha = fade;
    if (w.type === 'rain' || w.type === 'storm') {
      const slant = w.type === 'storm' ? -18 : -5;
      ctx.strokeStyle = darkTheme > 0.5 ? 'rgba(162, 210, 232, 0.55)' : 'rgba(30, 64, 175, 0.34)';
      ctx.lineWidth = 1.0;
      for (let i = 0; i < 40; i++) {
        const rx = ((i * 73 + t * 140) % (L.w + 60)) - 30;
        const ry = ((i * 47 + t * 380) % (L.h - 40));
        ctx.beginPath();
        ctx.moveTo(rx, ry);
        ctx.lineTo(rx + slant, ry + 18);
        ctx.stroke();
      }
    } else if (w.type === 'snow') {
      ctx.fillStyle = darkTheme > 0.5 ? 'rgba(244, 240, 232, 0.78)' : 'rgba(92, 134, 165, 0.45)';
      for (let i = 0; i < 36; i++) {
        const sx = (i * 59 + Math.sin(t * 1.4 + i) * 24) % L.w;
        const sy = (i * 37 + t * 65) % L.h;
        ctx.beginPath();
        ctx.arc(sx < 0 ? sx + L.w : sx, sy, 2.0, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    ctx.restore();
  };

  GenesisWorkbench.prototype._drawLightningBolts = function (ctx) {
    for (let i = 0; i < this.lightningBolts.length; i++) {
      const bolt = this.lightningBolts[i];
      const u = bolt.age / bolt.duration;
      const alpha = Math.pow(1 - u, 1.4);
      ctx.save();
      ctx.strokeStyle = 'rgba(154, 116, 56, ' + (alpha * 0.45) + ')';
      ctx.lineWidth = 7 * (1 - u * 0.3);
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      this._strokePath(ctx, bolt.pts);

      ctx.strokeStyle = 'rgba(30, 64, 175, ' + (alpha * 0.88) + ')';
      ctx.lineWidth = 2.0;
      this._strokePath(ctx, bolt.pts);

      for (let b = 0; b < bolt.branches.length; b++) {
        ctx.strokeStyle = 'rgba(154, 116, 56, ' + (alpha * 0.75) + ')';
        ctx.lineWidth = 1.2;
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

  GenesisWorkbench.prototype._drawTrailPoints = function (ctx) {
    for (let i = 0; i < this.trailPoints.length; i++) {
      const tp = this.trailPoints[i];
      const u = tp.age / tp.duration;
      ctx.fillStyle = rgba(tp.color, (1 - u) * 0.32);
      ctx.beginPath();
      ctx.arc(tp.x, tp.y, (1 - u) * 5.5 + 1, 0, Math.PI * 2);
      ctx.fill();
    }
  };

  GenesisWorkbench.prototype._drawMagneticInkArc = function (ctx, L, t, darkTheme) {
    if (!this.dragging || !this.dragging.moved) return;
    const d = this.dragging;
    if (d.partner) {
      const a = d.orb;
      const b = d.partner;
      const valid = !!DATA.lookupRecipe(a.elementId, b.elementId);
      ctx.save();
      ctx.strokeStyle = valid ? '#C84B31' : 'rgba(154, 116, 56, 0.55)';
      ctx.lineWidth = valid ? 1.5 : 1.0;
      const mx = (a.x + b.x) * 0.5 + Math.sin(t * 10) * 6;
      const my = (a.y + b.y) * 0.5 - 16;
      ctx.beginPath();
      ctx.moveTo(a.x, a.y);
      ctx.quadraticCurveTo(mx, my, b.x, b.y);
      ctx.stroke();
      ctx.restore();
    } else if (d.overCore) {
      ctx.save();
      ctx.strokeStyle = '#9A7438';
      ctx.lineWidth = 1.0;
      ctx.setLineDash([4, 5]);
      ctx.beginPath();
      ctx.moveTo(d.orb.x, d.orb.y);
      ctx.lineTo(L.cx, L.cy - 8);
      ctx.stroke();
      ctx.setLineDash([]);

      ctx.font = '400 12px "Noto Serif SC", Georgia, serif';
      ctx.fillStyle = darkTheme > 0.5 ? '#F2EDE4' : '#171614';
      ctx.textAlign = 'center';
      ctx.fillText(this.lang === 'en' ? 'Release to offer into the world' : '松手 · 置入微缩世界', L.cx, L.cy - 32);
      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawShockwaves = function (ctx) {
    for (let i = 0; i < this.shockwaves.length; i++) {
      const s = this.shockwaves[i];
      const u = s.age / s.duration;
      const r = lerp(10, s.maxR, 1 - Math.pow(1 - u, 3));
      ctx.save();
      ctx.strokeStyle = rgba(s.color, (1 - u) * 0.6);
      ctx.lineWidth = 1.4 * (1 - u) + 0.5;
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
      ctx.fillStyle = rgba(p.color, (1 - u) * 0.78);
      ctx.beginPath();
      ctx.arc(p.x, p.y, p.r * (1 - u * 0.4), 0, Math.PI * 2);
      ctx.fill();
    }
  };

  GenesisWorkbench.prototype._drawCeramicOrbs = function (ctx, L, t, darkTheme) {
    const labelColor = darkTheme > 0.5 ? '#F2EDE4' : '#171614';
    const subColor = darkTheme > 0.5 ? 'rgba(242, 237, 228, 0.55)' : 'rgba(23, 22, 20, 0.48)';

    for (let i = 0; i < this.orbs.length; i++) {
      const orb = this.orbs[i];
      const el = DATA.ELEMENT_BY_ID[orb.elementId];
      if (!el) continue;
      const glaze = CERAMIC_GLAZE[el.id] || {
        core: el.primaryColor,
        rim: el.accentColor,
        highlight: '#FFFDF8'
      };
      const isSelected = orb.uid === this.selectedOrbId;
      const isHover = orb.uid === this.hoverOrbId;
      const isDrag = this.dragging && this.dragging.orb === orb && this.dragging.moved;
      const bob = isDrag || orb.locked ? 0 : Math.sin(t * 2.0 + orb.phase) * 3.0;
      const shakeX = orb.shake > 0 ? Math.sin(orb.shake * 52) * 5 : 0;
      const ox = orb.x + shakeX;
      const oy = orb.y + bob - (isSelected ? 6 : isHover ? 3 : 0);
      const r = L.orbRadius * orb.scale * (isDrag ? 1.1 : isSelected ? 1.06 : 1.0);

      ctx.save();

      // Realistic soft warm ambient drop shadow on the open museum paper!
      if (!orb.locked) {
        const shY = isDrag ? oy + r * 1.35 : orb.homeY + L.orbRadius * 0.98;
        const shR = r * (isDrag ? 1.15 : 0.95);
        const sg = ctx.createRadialGradient(ox, shY, 1, ox, shY, shR);
        sg.addColorStop(0, darkTheme > 0.5 ? 'rgba(0,0,0,0.48)' : 'rgba(34, 27, 18, 0.22)');
        sg.addColorStop(0.6, darkTheme > 0.5 ? 'rgba(0,0,0,0.18)' : 'rgba(34, 27, 18, 0.08)');
        sg.addColorStop(1, 'rgba(0,0,0,0)');
        ctx.fillStyle = sg;
        ctx.beginPath();
        ctx.ellipse(ox, shY, shR, shR * 0.36, 0, 0, Math.PI * 2);
        ctx.fill();
      }

      // Delicate hairline selection ring (zero neon glow!)
      if (isSelected || isHover || (this.dragging && this.dragging.partner === orb)) {
        ctx.strokeStyle = isSelected ? '#C84B31' : '#9A7438';
        ctx.lineWidth = 1.0;
        ctx.beginPath();
        ctx.arc(ox, oy, r + 5.5, 0, Math.PI * 2);
        ctx.stroke();
      }

      // Tactile glazed ceramic / blown-glass sphere body
      const bodyGrad = ctx.createRadialGradient(ox - r * 0.34, oy - r * 0.34, r * 0.08, ox, oy, r);
      bodyGrad.addColorStop(0, glaze.highlight);
      bodyGrad.addColorStop(0.28, glaze.rim);
      bodyGrad.addColorStop(0.82, glaze.core);
      bodyGrad.addColorStop(1, rgba(glaze.core, 0.95));
      ctx.fillStyle = bodyGrad;
      ctx.beginPath();
      ctx.arc(ox, oy, r, 0, Math.PI * 2);
      ctx.fill();

      // Subtle ceramic rim sheen
      ctx.strokeStyle = 'rgba(255, 252, 245, 0.55)';
      ctx.lineWidth = 0.8;
      ctx.beginPath();
      ctx.arc(ox, oy, r - 0.4, 0, Math.PI * 2);
      ctx.stroke();

      // Tiny blown-glass specular pinpoint
      ctx.fillStyle = 'rgba(255, 255, 255, 0.86)';
      ctx.beginPath();
      ctx.ellipse(ox - r * 0.32, oy - r * 0.32, r * 0.17, r * 0.11, -0.6, 0, Math.PI * 2);
      ctx.fill();

      // Pure frameless editorial typography beneath sphere (NO pill background!)
      ctx.fillStyle = labelColor;
      ctx.font = '500 12.5px "Noto Serif SC", "Songti SC", Georgia, serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'top';
      ctx.fillText(this.lang === 'en' ? el.nameEn : el.nameZh, ox, oy + r + 9);

      if (!L.compact) {
        ctx.fillStyle = subColor;
        ctx.font = '400 9px "Inter", -apple-system, sans-serif';
        ctx.fillText((this.lang === 'en' ? el.nameZh : el.nameEn).toUpperCase(), ox, oy + r + 25);
      }

      ctx.restore();
    }
  };

  GenesisWorkbench.prototype._drawWhisperInscription = function (ctx, L, darkTheme, cosmosMix) {
    if (this.showFinaleBanner) {
      const msg = this.lang === 'en'
        ? '“The world began with nothing — until you reached out your hand.”'
        : '「世界最初一无所有，直到你伸出了手。」';
      ctx.save();
      ctx.font = 'italic 400 15px "Instrument Serif", "Noto Serif SC", Georgia, serif';
      ctx.fillStyle = cosmosMix > 0.4 || darkTheme > 0.5 ? '#F2EDE4' : '#171614';
      ctx.textAlign = 'center';
      ctx.fillText(msg, L.cx, 26);
      ctx.restore();
    }

    if (this.whisperCaption) {
      const wc = this.whisperCaption;
      const a = wc.age < 0.25 ? wc.age / 0.25 : wc.age > wc.duration - 0.6 ? (wc.duration - wc.age) / 0.6 : 1;
      ctx.save();
      ctx.globalAlpha = clamp(a, 0, 1);
      ctx.font = '400 13px "Noto Serif SC", "Instrument Serif", Georgia, serif';
      ctx.fillStyle = cosmosMix > 0.45 || darkTheme > 0.5 ? '#E5C88F' : '#6A5332';
      ctx.textAlign = 'center';
      ctx.fillText(wc.text, L.cx, this.showFinaleBanner ? 48 : 24);
      ctx.restore();
    }
  };

  global.GenesisWorkbench = GenesisWorkbench;
})(window);
