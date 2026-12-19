/* Genesis Lab — Zero-Dependency Web Audio Procedural Alchemical Synthesizer (Muted by default) */
(function (global) {
  'use strict';

  function GenesisAudio() {
    this.enabled = false;
    this.ctx = null;
    this.noiseBuf = null;
  }

  GenesisAudio.prototype.ensureContext = function () {
    if (!this.ctx) {
      const AC = global.AudioContext || global.webkitAudioContext;
      if (!AC) return null;
      this.ctx = new AC();
      this._buildNoiseBuffer();
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(function () {});
    }
    return this.ctx;
  };

  GenesisAudio.prototype._buildNoiseBuffer = function () {
    const ctx = this.ctx;
    if (!ctx) return;
    const len = Math.floor(ctx.sampleRate * 2.2);
    const buf = ctx.createBuffer(1, len, ctx.sampleRate);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) {
      data[i] = Math.random() * 2 - 1;
    }
    this.noiseBuf = buf;
  };

  GenesisAudio.prototype.toggle = function () {
    this.enabled = !this.enabled;
    if (this.enabled) {
      this.ensureContext();
      this.playChime(587.33, 0.16, 0.25, 'sine');
      this.playChime(880, 0.14, 0.35, 'triangle', 0.06);
    }
    return this.enabled;
  };

  GenesisAudio.prototype.playChime = function (freq, gainVal, dur, type, delaySec) {
    if (!this.enabled) return;
    const ctx = this.ensureContext();
    if (!ctx) return;
    const t0 = ctx.currentTime + (delaySec || 0);
    const osc = ctx.createOscillator();
    const g = ctx.createGain();
    osc.type = type || 'sine';
    osc.frequency.setValueAtTime(freq, t0);
    g.gain.setValueAtTime(0.0001, t0);
    g.gain.exponentialRampToValueAtTime(gainVal, t0 + 0.015);
    g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
    osc.connect(g);
    g.connect(ctx.destination);
    osc.start(t0);
    osc.stop(t0 + dur + 0.03);
  };

  GenesisAudio.prototype.pick = function () {
    if (!this.enabled) return;
    this.playChime(659.25, 0.09, 0.16, 'sine', 0);
    this.playChime(1318.5, 0.04, 0.12, 'triangle', 0.015);
  };

  GenesisAudio.prototype.spawn = function () {
    if (!this.enabled) return;
    this.playChime(523.25, 0.08, 0.18, 'sine', 0);
    this.playChime(783.99, 0.07, 0.22, 'triangle', 0.045);
  };

  GenesisAudio.prototype.reject = function () {
    if (!this.enabled) return;
    const ctx = this.ensureContext();
    if (!ctx) return;
    const t0 = ctx.currentTime;
    const osc = ctx.createOscillator();
    const g = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(210, t0);
    osc.frequency.exponentialRampToValueAtTime(125, t0 + 0.18);
    g.gain.setValueAtTime(0.0001, t0);
    g.gain.exponentialRampToValueAtTime(0.11, t0 + 0.012);
    g.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.22);
    osc.connect(g);
    g.connect(ctx.destination);
    osc.start(t0);
    osc.stop(t0 + 0.25);
  };

  GenesisAudio.prototype.synthSubtle = function () {
    if (!this.enabled) return;
    const notes = [523.25, 659.25, 987.77];
    for (let i = 0; i < notes.length; i++) {
      this.playChime(notes[i], 0.09 - i * 0.015, 0.38, 'sine', i * 0.045);
    }
  };

  GenesisAudio.prototype.synthIconic = function () {
    if (!this.enabled) return;
    const notes = [293.66, 440, 587.33, 880, 1174.66];
    for (let i = 0; i < notes.length; i++) {
      this.playChime(notes[i], 0.09, 0.65, i < 2 ? 'triangle' : 'sine', i * 0.05);
    }
  };

  GenesisAudio.prototype.thunder = function () {
    if (!this.enabled) return;
    const ctx = this.ensureContext();
    if (!ctx || !this.noiseBuf) return;
    const t0 = ctx.currentTime;

    // Crack impulse
    const crack = ctx.createBufferSource();
    crack.buffer = this.noiseBuf;
    const hp = ctx.createBiquadFilter();
    hp.type = 'bandpass';
    hp.frequency.setValueAtTime(1400, t0);
    hp.Q.value = 1.2;
    const cg = ctx.createGain();
    cg.gain.setValueAtTime(0.001, t0);
    cg.gain.exponentialRampToValueAtTime(0.28, t0 + 0.012);
    cg.gain.exponentialRampToValueAtTime(0.0008, t0 + 0.24);
    crack.connect(hp);
    hp.connect(cg);
    cg.connect(ctx.destination);
    crack.start(t0);
    crack.stop(t0 + 0.28);

    // Rolling low thunder
    const rumble = ctx.createBufferSource();
    rumble.buffer = this.noiseBuf;
    const lp = ctx.createBiquadFilter();
    lp.type = 'lowpass';
    lp.frequency.setValueAtTime(220, t0 + 0.03);
    lp.frequency.exponentialRampToValueAtTime(62, t0 + 1.55);
    const rg = ctx.createGain();
    rg.gain.setValueAtTime(0.001, t0);
    rg.gain.exponentialRampToValueAtTime(0.32, t0 + 0.08);
    rg.gain.exponentialRampToValueAtTime(0.09, t0 + 0.7);
    rg.gain.exponentialRampToValueAtTime(0.0005, t0 + 1.65);
    rumble.connect(lp);
    lp.connect(rg);
    rg.connect(ctx.destination);
    rumble.start(t0);
    rumble.stop(t0 + 1.7);

    // Electric zing harmonic
    this.playChime(1480, 0.06, 0.25, 'sawtooth', 0);
  };

  GenesisAudio.prototype.rain = function () {
    if (!this.enabled) return;
    const ctx = this.ensureContext();
    if (!ctx || !this.noiseBuf) return;
    const t0 = ctx.currentTime;
    const src = ctx.createBufferSource();
    src.buffer = this.noiseBuf;
    const bp = ctx.createBiquadFilter();
    bp.type = 'bandpass';
    bp.frequency.setValueAtTime(2600, t0);
    bp.Q.value = 0.8;
    const g = ctx.createGain();
    g.gain.setValueAtTime(0.001, t0);
    g.gain.linearRampToValueAtTime(0.075, t0 + 0.16);
    g.gain.exponentialRampToValueAtTime(0.0005, t0 + 1.15);
    src.connect(bp);
    bp.connect(g);
    g.connect(ctx.destination);
    src.start(t0);
    src.stop(t0 + 1.2);
    this.playChime(587.33, 0.07, 0.45, 'sine', 0.04);
    this.playChime(880, 0.06, 0.55, 'sine', 0.11);
  };

  GenesisAudio.prototype.snow = function () {
    if (!this.enabled) return;
    const bells = [1046.5, 1318.5, 1567.98, 2093.0];
    for (let i = 0; i < bells.length; i++) {
      this.playChime(bells[i], 0.055, 0.55, 'sine', i * 0.065);
    }
  };

  GenesisAudio.prototype.rainbow = function () {
    if (!this.enabled) return;
    const arp = [523.25, 659.25, 783.99, 987.77, 1174.66, 1318.5, 1567.98];
    for (let i = 0; i < arp.length; i++) {
      this.playChime(arp[i], 0.07, 0.72, 'sine', i * 0.055);
    }
  };

  GenesisAudio.prototype.sunburst = function () {
    if (!this.enabled) return;
    const chord = [392.0, 493.88, 587.33, 783.99, 1174.66];
    for (let i = 0; i < chord.length; i++) {
      this.playChime(chord[i], 0.075, 0.85, i < 2 ? 'triangle' : 'sine', i * 0.04);
    }
  };

  GenesisAudio.prototype.starTease = function () {
    if (!this.enabled) return;
    const stars = [880, 1108.73, 1318.5, 1760, 2217.46];
    for (let i = 0; i < stars.length; i++) {
      this.playChime(stars[i], 0.05, 0.8, 'sine', i * 0.07);
    }
  };

  GenesisAudio.prototype.playSynthesis = function (element) {
    if (!this.enabled || !element) return;
    const vfx = element.vfx || { tier: 'subtle', weather: null };
    if (vfx.weather === 'lightning' || vfx.weather === 'storm') {
      this.thunder();
    } else if (vfx.weather === 'rain') {
      this.rain();
    } else if (vfx.weather === 'snow') {
      this.snow();
    } else if (vfx.weather === 'rainbow') {
      this.rainbow();
    } else if (vfx.weather === 'sunburst') {
      this.sunburst();
    } else if (vfx.weather === 'star_tease') {
      this.starTease();
    } else if (vfx.tier === 'iconic') {
      this.synthIconic();
    } else {
      this.synthSubtle();
    }
  };

  GenesisAudio.prototype.evolve = function (stageIndex) {
    if (!this.enabled) return;
    if (stageIndex >= 7) {
      this.finale();
      return;
    }
    const base = 220 * Math.pow(1.06, stageIndex);
    const ratios = [1, 1.25, 1.5, 2, 2.5];
    for (let i = 0; i < ratios.length; i++) {
      this.playChime(base * ratios[i], 0.075, 1.05, i === 0 ? 'triangle' : 'sine', i * 0.065);
    }
  };

  GenesisAudio.prototype.finale = function () {
    if (!this.enabled) return;
    const chord = [196.0, 293.66, 392.0, 493.88, 587.33, 783.99, 987.77, 1174.66, 1567.98];
    for (let i = 0; i < chord.length; i++) {
      this.playChime(chord[i], 0.068, 1.85, i < 3 ? 'triangle' : 'sine', i * 0.075);
    }
  };

  global.GenesisAudio = GenesisAudio;
})(window);
