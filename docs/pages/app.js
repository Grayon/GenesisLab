/* Genesis Lab v2 — Scrollytelling Atmosphere Engine, Curtain Reveal, Sticky Evolution Theater & Editorial Codex */
(function (global) {
  'use strict';

  const DATA = global.GENESIS_DATA;

  function $(id) {
    return document.getElementById(id);
  }

  function clamp(v, lo, hi) {
    return v < lo ? lo : v > hi ? hi : v;
  }

  function lerp(a, b, t) {
    return a + (b - a) * t;
  }

  function smoothstep(edge0, edge1, x) {
    const t = clamp((x - edge0) / (edge1 - edge0), 0, 1);
    return t * t * (3 - 2 * t);
  }

  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  // 5-Plate Evolution Theater Chapters (mapped to the 5 authentic Vulkan captures + 8 game stages)
  const THEATER_CHAPTERS = [
    {
      numeral: '01 — 02',
      roman: 'I',
      shotIdx: 0,
      src: './submission/screenshot_01_workbench.png',
      titleZh: '空环与初海',
      titleEn: 'The Silent Astrolabe & First Sea',
      descZh: '七十三点七厘米的悬浮星盘静候掌心。将第一滴「水」置入圆环，澄澈的潮汐便沿着黄铜刻度缓缓漾开。',
      descEn: 'A 73.7 cm tabletop astrolabe awaits your hand. Offer a single drop of Water and the first tide ripples across the brass meridian.',
      formulaZh: '置入「水」  →  阶段二 · 沧海初生',
      formulaEn: 'Offer Water  →  Stage 02 · First Ocean',
      plateLabelZh: 'PLATE I · 73.7 CM DESK ASTROLABE & THREE-WINDOW SPATIAL UI',
      plateLabelEn: 'PLATE I · 73.7 CM DESK ASTROLABE & THREE-WINDOW SPATIAL UI'
    },
    {
      numeral: '03 — 04',
      roman: 'II',
      shotIdx: 1,
      src: './submission/screenshot_02_rainbow_island.png',
      titleZh: '岛屿破水与雨后虹桥',
      titleEn: 'Rising Stone & Prism Arch',
      descZh: '水与土揉合出湿润新岸，层层岩脊破浪升起；当暖阳穿过高空云絮，七色虹桥横跨微缩雪峰。',
      descEn: 'Water and Earth knead a damp shore until stone ridges break the surf; when sunlight pierces drifting cloud, a seven-hued prism spans the peak.',
      formulaZh: '水 + 土 → 泥土   ·   泥土 + 土 → 岛屿   ·   云 + 太阳 → 彩虹',
      formulaEn: 'Water + Earth → Mud   ·   Mud + Earth → Island   ·   Cloud + Sun → Rainbow',
      plateLabelZh: 'PLATE II · HIGH-SATURATION 3D RAINBOW ARCH ACROSS MICRO-ISLAND',
      plateLabelEn: 'PLATE II · HIGH-SATURATION 3D RAINBOW ARCH ACROSS MICRO-ISLAND'
    },
    {
      numeral: '05',
      roman: 'III',
      shotIdx: 2,
      src: './submission/screenshot_03_lightning_strike.png',
      titleZh: '天降雷霆与草木初萌',
      titleEn: 'Skyward Forked Thunder',
      descZh: '柔云撞见火种的刹那，十八段分叉闪电自现实房间穹顶劈落实验台，紧随其后的甘霖唤醒满岛松林。',
      descEn: 'Where cloud meets fire, an eighteen-segment forked bolt strikes from your ceiling to the bench as rain awakens emerald pines.',
      formulaZh: '云 + 火 → 雷电   ·   云 + 水 → 雨   ·   土 + 雨 → 植物',
      formulaEn: 'Cloud + Fire → Lightning   ·   Cloud + Water → Rain   ·   Earth + Rain → Plant',
      plateLabelZh: 'PLATE III · 18-SEGMENT FORKED 3D LIGHTNING & PROCEDURAL THUNDER',
      plateLabelEn: 'PLATE III · 18-SEGMENT FORKED 3D LIGHTNING & PROCEDURAL THUNDER'
    },
    {
      numeral: '06 — 07',
      roman: 'IV',
      shotIdx: 3,
      src: './submission/screenshot_04_village.png',
      titleZh: '万物苏醒与灯火人间',
      titleEn: 'Spirit Fauna & Harbor Hearth',
      descZh: '灵鹿跃过溪谷木桥，海鸟绕峰盘旋；远行者在环海处筑起木屋与红白灯塔，暮色里升起第一缕炊烟。',
      descEn: 'Spirit deer bound over creek bridges while travelers raise timber cottages and a coastal beacon, sending the first hearth smoke to sea.',
      formulaZh: '植物 + 水 → 生命   ·   生命 + 土 → 旅者   ·   旅者 + 岛屿 → 村落',
      formulaEn: 'Plant + Water → Life   ·   Life + Earth → Traveler   ·   Traveler + Island → Village',
      plateLabelZh: 'PLATE IV · LIVING ECOSYSTEM, TIMBER VILLAGE & HARBOR LIGHTHOUSE',
      plateLabelEn: 'PLATE IV · LIVING ECOSYSTEM, TIMBER VILLAGE & HARBOR LIGHTHOUSE'
    },
    {
      numeral: '08',
      roman: 'V',
      shotIdx: 4,
      src: './submission/screenshot_05_cosmic_finale.png',
      titleZh: '创世星海终幕',
      titleEn: 'The Room-Scale Starfield',
      descZh: '当螺旋星系与人间灯窗彼此映照，星轨越过桌沿向整个房间四壁铺开——世界最初一无所有，直到你伸出了手。',
      descEn: 'When spiral galaxies mirror village windows, starlight spills past the table edge across your walls—the world began with nothing, until you reached out.',
      formulaZh: '火 + 火 → 星辰   ·   星辰 + 星辰 → 星系   ·   星系 + 村落 → 创世宇宙',
      formulaEn: 'Fire + Fire → Star   ·   Star + Star → Galaxy   ·   Galaxy + Village → Cosmos',
      plateLabelZh: 'PLATE V · STAGE 8/8 FULL-ROOM COSMIC FINALE',
      plateLabelEn: 'PLATE V · STAGE 8/8 FULL-ROOM COSMIC FINALE'
    }
  ];

  // Opening Celestial Navy (#091328, matching cover_landscape outer sky!) -> Sunlit Warm Museum Alabaster (#F4F0E8) -> Cosmic Midnight (#090C14)
  const OPENING_STOPS = [
    { t: 0.00, bg: [9, 19, 40],     ink: [242, 237, 228], inkAlpha: 0.64, lineAlpha: 0.17, accent: [212, 171, 106], drawer: [14, 22, 41] },
    { t: 0.44, bg: [28, 36, 54],    ink: [238, 232, 222], inkAlpha: 0.60, lineAlpha: 0.16, accent: [204, 163, 98],  drawer: [24, 30, 44] },
    { t: 0.64, bg: [234, 227, 214], ink: [23, 22, 20],    inkAlpha: 0.56, lineAlpha: 0.14, accent: [154, 116, 56],  drawer: [236, 230, 218] },
    { t: 1.00, bg: [244, 240, 232], ink: [23, 22, 20],    inkAlpha: 0.56, lineAlpha: 0.13, accent: [154, 116, 56],  drawer: [239, 234, 224] }
  ];

  // Multi-stop Day-to-Cosmos Palette Stops (avoids muddy mid-grey, guarantees crisp contrast!)
  const PALETTE_STOPS = [
    { t: 0.00, bg: [244, 240, 232], ink: [23, 22, 20], inkAlpha: 0.56, lineAlpha: 0.13, accent: [154, 116, 56], drawer: [239, 234, 224] },
    { t: 0.34, bg: [236, 229, 216], ink: [23, 22, 20], inkAlpha: 0.56, lineAlpha: 0.14, accent: [150, 112, 52], drawer: [233, 226, 212] },
    { t: 0.56, bg: [34, 36, 46],    ink: [238, 232, 221], inkAlpha: 0.62, lineAlpha: 0.15, accent: [204, 163, 98], drawer: [24, 26, 35] },
    { t: 1.00, bg: [9, 12, 20],     ink: [242, 237, 228], inkAlpha: 0.58, lineAlpha: 0.14, accent: [212, 171, 106], drawer: [14, 18, 28] }
  ];

  function sampleStops(stops, mix) {
    const m = clamp(mix, 0, 1);
    let a = stops[0];
    let b = stops[stops.length - 1];
    for (let i = 0; i < stops.length - 1; i++) {
      if (m >= stops[i].t && m <= stops[i + 1].t) {
        a = stops[i];
        b = stops[i + 1];
        break;
      }
    }
    const span = b.t - a.t || 1;
    const u = smoothstep(0, 1, (m - a.t) / span);
    const rgb = function (c1, c2) {
      return [
        Math.round(lerp(c1[0], c2[0], u)),
        Math.round(lerp(c1[1], c2[1], u)),
        Math.round(lerp(c1[2], c2[2], u))
      ];
    };
    return {
      bg: rgb(a.bg, b.bg),
      ink: rgb(a.ink, b.ink),
      accent: rgb(a.accent, b.accent),
      drawer: rgb(a.drawer, b.drawer),
      inkAlpha: lerp(a.inkAlpha, b.inkAlpha, u),
      lineAlpha: lerp(a.lineAlpha, b.lineAlpha, u)
    };
  }

  let lang = 'zh';
  let wb = null;
  let audio = null;
  let latestWbState = null;

  let activeCodexCategory = 'all';
  let codexQuery = '';
  let selectedCodexId = 'water';
  let activeTheaterIdx = 0;
  let lightboxIndex = 0;

  // Smooth rAF scroll lerping state
  let curScrollY = 0;
  let targetScrollY = 0;

  function elName(id) {
    const el = DATA.ELEMENT_BY_ID[id];
    if (!el) return id;
    return lang === 'en' ? el.nameEn : el.nameZh;
  }

  function sphereCss(el) {
    return 'background: radial-gradient(circle at 32% 28%, #FFFDF8 0%, ' + el.accentColor + ' 32%, ' + el.primaryColor + ' 88%);';
  }

  /* =========================================================
     Workbench Frameless Ledger Synchronization
     ========================================================= */
  function syncWorkbenchUI(state) {
    latestWbState = state;
    const st = DATA.WORLD_STAGES[state.worldStage] || DATA.WORLD_STAGES[0];

    const stageEl = $('ledger-stage');
    if (stageEl) {
      stageEl.textContent = '0' + (st.index + 1) + ' / 08 · ' + (lang === 'en' ? st.titleEn : st.titleZh);
    }

    const discEl = $('ledger-discovered');
    if (discEl) {
      discEl.textContent = String(state.discovered.size).padStart(2, '0') + ' / 40';
    }

    const scenEl = $('ledger-scenery');
    if (scenEl) {
      scenEl.textContent = String(state.bonusEffects.size).padStart(2, '0') + ' / 15';
    }

    const demoBtn = $('btn-demo');
    if (demoBtn) {
      demoBtn.classList.toggle('is-active', state.isDemo);
      if (state.isDemo) {
        demoBtn.textContent = (lang === 'en' ? 'Exit 30s Choreography' : '退出三十秒演绎') + (state.demoStepLabel ? ' (' + state.demoStepLabel + ')' : '');
      } else {
        demoBtn.textContent = lang === 'en' ? '30s Guided Choreography' : '30s 自动演绎';
      }
    }

    const injectBtn = $('btn-inject-selected');
    if (injectBtn) {
      const sel = state.orbs.find(function (o) { return o.uid === state.selectedOrbId; });
      if (sel && !state.isDemo) {
        injectBtn.disabled = false;
        injectBtn.textContent = lang === 'en'
          ? 'Offer ' + elName(sel.elementId) + ' to Ring'
          : '将「' + elName(sel.elementId) + '」置入世界';
      } else {
        injectBtn.disabled = true;
        injectBtn.textContent = lang === 'en' ? 'Offer Selected' : '置入世界';
      }
    }

    // Whisper Oracle sentence
    const oracleEl = $('oracle-whisper');
    if (oracleEl) {
      const hint = DATA.computeOracleHint(state.discovered, state.worldStage);
      if (hint.type === 'inject') {
        oracleEl.textContent = lang === 'en'
          ? 'Oracle — Offer “' + elName(hint.targetId) + '” into the center ring to awaken Chapter 0' + (hint.stage.index + 1) + ' (' + hint.stage.titleEn + ').'
          : '神谕 —— 将「' + elName(hint.targetId) + '」拖入中央星盘，开启第 0' + (hint.stage.index + 1) + ' 幕「' + hint.stage.titleZh + '」。';
      } else if (hint.type === 'craft') {
        const r = hint.recipe;
        const target = DATA.ELEMENT_BY_ID[r.result];
        oracleEl.textContent = lang === 'en'
          ? 'Oracle — Fuse ' + elName(r.a) + ' + ' + elName(r.b) + ' → ' + elName(r.result) + ' (“' + target.descriptionEn + '”)'
          : '神谕 —— 「' + elName(r.a) + '」与「' + elName(r.b) + '」相融可得「' + elName(r.result) + '」：' + target.hintClueZh;
      } else {
        oracleEl.textContent = lang === 'en'
          ? 'Oracle — All forty elements and eight chapters have been awakened.'
          : '神谕 —— 四十种物象与八幕创世皆已圆满。';
      }
    }

    // Frameless Ceramic Glaze Beads
    const beadsEl = $('wb-beads');
    if (beadsEl) {
      const ids = Array.from(state.discovered);
      let html = '';
      for (let i = 0; i < ids.length; i++) {
        const el = DATA.ELEMENT_BY_ID[ids[i]];
        if (!el) continue;
        html += '<button type="button" class="bead-item" data-spawn="' + el.id + '" title="' + escapeHtml(lang === 'en' ? 'Place ' + el.nameEn + ' on bench' : '取一枚「' + el.nameZh + '」置入台面') + '">'
          + '<span class="bead-dot" style="' + sphereCss(el) + '"></span>'
          + '<span>' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh) + '</span>'
          + '</button>';
      }
      beadsEl.innerHTML = html;
    }
  }

  /* =========================================================
     Sticky Evolution Theater Rendering
     ========================================================= */
  function initTheaterDOM() {
    const ticksEl = $('theater-ticks');
    if (ticksEl) {
      let tHtml = '';
      THEATER_CHAPTERS.forEach(function (ch, idx) {
        tHtml += '<button type="button" class="theater-tick' + (idx === 0 ? ' is-active' : '') + '" data-theater-jump="' + idx + '">'
          + ch.roman
          + '</button>';
      });
      ticksEl.innerHTML = tHtml;
    }
    applyTheaterChapter(0);
  }

  function applyTheaterChapter(idx) {
    activeTheaterIdx = idx;
    const ch = THEATER_CHAPTERS[idx] || THEATER_CHAPTERS[0];
    if ($('theater-numeral')) $('theater-numeral').textContent = ch.numeral;
    if ($('theater-title')) $('theater-title').textContent = lang === 'en' ? ch.titleEn : ch.titleZh;
    if ($('theater-desc')) $('theater-desc').textContent = lang === 'en' ? ch.descEn : ch.descZh;
    if ($('theater-formula')) $('theater-formula').textContent = lang === 'en' ? ch.formulaEn : ch.formulaZh;
    if ($('theater-plate-label')) $('theater-plate-label').textContent = lang === 'en' ? ch.plateLabelEn : ch.plateLabelZh;

    const ticks = document.querySelectorAll('.theater-tick');
    for (let i = 0; i < ticks.length; i++) {
      ticks[i].classList.toggle('is-active', i === idx);
    }
  }

  /* =========================================================
     60fps Scrollytelling & Seamless Day-to-Cosmos Engine
     ========================================================= */
  function computeScrollScene(y) {
    const vh = Math.max(global.innerHeight, 1);
    const docH = Math.max(document.documentElement.scrollHeight - vh, 1);
    const pageProgress = clamp(y / docH, 0, 1);

    // 1. Opening Uncropped Celestial Showcase -> Dawn Transition into Warm Museum Alabaster (#F4F0E8)
    const prologueEl = $('prologue');
    const benchEl = $('workbench');
    const rootStyle = document.documentElement.style;
    let dawnMix = 1; // 0 = opening starlight navy (#091328), 1 = sunlit warm alabaster (#F4F0E8)

    if (prologueEl) {
      const pH = Math.max(prologueEl.offsetHeight, 1);
      const p = clamp(y / pH, 0, 1);
      // Subtle vertical parallax drift & soft dissolve as user scrolls toward the ceramic bench — NEVER scales > 1 or crops!
      rootStyle.setProperty('--hero-drift', (p * 34).toFixed(1) + 'px');
      rootStyle.setProperty('--hero-fade', (1 - smoothstep(0.32, 0.92, p)).toFixed(3));

      const dawnStart = pH * 0.22;
      const dawnEnd = benchEl ? Math.max(benchEl.offsetTop - vh * 0.22, dawnStart + 140) : pH * 0.85;
      dawnMix = smoothstep(dawnStart, dawnEnd, y);
    }

    // 2. Sticky Evolution Theater Cross-Dissolve, Ken-Burns & Alabaster -> Cosmic Midnight Melt
    const theaterEl = $('evolution');
    let nightMix = 0;
    if (theaterEl) {
      const rectTop = theaterEl.offsetTop;
      const span = Math.max(theaterEl.offsetHeight - vh, 1);
      const tp = clamp((y - rectTop) / span, 0, 1);

      // Night mix begins gracefully around Plate III (Lightning) and reaches full Cosmic Midnight at Plate V!
      if (y < rectTop) {
        nightMix = 0;
      } else if (y > rectTop + span) {
        nightMix = 1;
      } else {
        nightMix = smoothstep(0.32, 0.84, tp);
      }

      // Cross-dissolve 5 photographic plates + subtle Ken-Burns drift
      const plates = document.querySelectorAll('.theater-plate');
      const count = THEATER_CHAPTERS.length;
      const scaled = tp * (count - 1);
      const nearestIdx = clamp(Math.round(scaled), 0, count - 1);

      for (let i = 0; i < plates.length; i++) {
        const dist = Math.abs(scaled - i);
        const alpha = clamp(1 - dist, 0, 1);
        const smoothA = alpha * alpha * (3 - 2 * alpha);
        const kbScale = lerp(1.055, 1.0, smoothA);
        plates[i].style.opacity = smoothA.toFixed(3);
        plates[i].style.transform = 'scale(' + kbScale.toFixed(4) + ')';
      }

      if (nearestIdx !== activeTheaterIdx) {
        applyTheaterChapter(nearestIdx);
      }
    }

    // 3. Apply Smoothly Interpolated Starlight Opening -> Warm Alabaster Museum -> Cosmic Finale CSS Variables
    const pal = dawnMix < 0.999 && nightMix === 0
      ? sampleStops(OPENING_STOPS, dawnMix)
      : sampleStops(PALETTE_STOPS, nightMix);
    const effectiveDarkness = Math.max(1 - dawnMix, nightMix);

    rootStyle.setProperty('--bg', 'rgb(' + pal.bg.join(',') + ')');
    rootStyle.setProperty('--ink', 'rgb(' + pal.ink.join(',') + ')');
    rootStyle.setProperty('--chrome-ink', 'rgb(' + pal.ink.join(',') + ')');
    rootStyle.setProperty('--muted', 'rgba(' + pal.ink.join(',') + ',' + pal.inkAlpha.toFixed(2) + ')');
    rootStyle.setProperty('--hairline', 'rgba(' + pal.ink.join(',') + ',' + pal.lineAlpha.toFixed(2) + ')');
    rootStyle.setProperty('--accent', 'rgb(' + pal.accent.join(',') + ')');
    rootStyle.setProperty('--drawer-bg', 'rgb(' + pal.drawer.join(',') + ')');

    if (wb) wb.setNightMix(effectiveDarkness);

    // 4. Corner progress & chapter whisper
    const pctEl = $('corner-progress');
    if (pctEl) {
      pctEl.textContent = String(Math.round(pageProgress * 100)).padStart(2, '0') + '%';
    }
    const chapEl = $('corner-chapter');
    if (chapEl) {
      let labelZh = 'I · 序幕', labelEn = 'I · PROLOGUE';
      if (pageProgress > 0.86) { labelZh = 'V · 终章与三部曲'; labelEn = 'V · NEXT CHAPTER'; }
      else if (pageProgress > 0.66) { labelZh = 'IV · 星穹物象录'; labelEn = 'IV · CELESTIAL CODEX'; }
      else if (pageProgress > 0.31) { labelZh = 'III · 八幕演化剧场'; labelEn = 'III · EVOLUTION THEATER'; }
      else if (pageProgress > 0.14) { labelZh = 'II · 掌中陶瓷炼金台'; labelEn = 'II · CERAMIC WORKBENCH'; }
      chapEl.textContent = lang === 'en' ? labelEn : labelZh;
    }
  }

  function startScrollEngine() {
    targetScrollY = global.scrollY || global.pageYOffset || 0;
    curScrollY = targetScrollY;
    computeScrollScene(curScrollY);

    global.addEventListener('scroll', function () {
      targetScrollY = global.scrollY || global.pageYOffset || 0;
      // If user or automated test jumps a large distance instantaneously, snap 82% immediately so visual settles fast
      if (Math.abs(targetScrollY - curScrollY) > global.innerHeight * 0.45) {
        curScrollY = lerp(curScrollY, targetScrollY, 0.82);
      }
    }, { passive: true });

    global.addEventListener('resize', function () {
      targetScrollY = global.scrollY || global.pageYOffset || 0;
      curScrollY = targetScrollY;
      computeScrollScene(curScrollY);
    });

    function tick() {
      const diff = targetScrollY - curScrollY;
      if (Math.abs(diff) > 0.15) {
        curScrollY += diff * 0.24;
        computeScrollScene(curScrollY);
      } else if (curScrollY !== targetScrollY) {
        curScrollY = targetScrollY;
        computeScrollScene(curScrollY);
      }
      global.requestAnimationFrame(tick);
    }
    global.requestAnimationFrame(tick);
  }

  /* =========================================================
     Hairline-Ruled 40-Element Typographic Index & Specimen Note
     ========================================================= */
  function renderCodexTabs() {
    const wrap = $('codex-tabs');
    if (!wrap) return;
    let html = '';
    DATA.CATEGORIES.forEach(function (cat) {
      const count = cat.id === 'all'
        ? DATA.ELEMENTS.length
        : DATA.ELEMENTS.filter(function (e) { return e.category === cat.id; }).length;
      html += '<button type="button" class="codex-tab' + (activeCodexCategory === cat.id ? ' is-active' : '') + '" data-cat="' + cat.id + '">'
        + escapeHtml(lang === 'en' ? cat.en : cat.zh) + ' ' + String(count).padStart(2, '0')
        + '</button>';
    });
    wrap.innerHTML = html;
  }

  function renderCodexLedger() {
    const ledger = $('codex-ledger');
    if (!ledger) return;
    const q = codexQuery.trim().toLowerCase();
    const list = DATA.ELEMENTS.filter(function (el) {
      if (activeCodexCategory !== 'all' && el.category !== activeCodexCategory) return false;
      if (!q) return true;
      const hay = [
        el.id, el.nameZh, el.nameEn, el.descriptionZh, el.descriptionEn,
        el.scenery ? el.scenery.zh + ' ' + el.scenery.en : ''
      ].join(' ').toLowerCase();
      return hay.indexOf(q) !== -1;
    });

    if (!list.length) {
      ledger.innerHTML = '<div style="padding:28px 0;color:var(--muted);font-size:13.5px;">'
        + (lang === 'en' ? 'No matching entry in the forty elements.' : '未检索到相符物象，可尝试「雷电」「彩虹」或「星辰」。')
        + '</div>';
      return;
    }

    if (!list.some(function (e) { return e.id === selectedCodexId; })) {
      selectedCodexId = list[0].id;
    }

    let html = '';
    list.forEach(function (el) {
      const globalIdx = DATA.ELEMENTS.indexOf(el) + 1;
      let roleTag = '';
      if (el.isMilestone) roleTag = lang === 'en' ? 'GENESIS' : '创世主线';
      else if (el.scenery) roleTag = lang === 'en' ? 'LANDMARK' : '风物';
      else if (el.vfx.tier === 'weather') roleTag = lang === 'en' ? 'CELESTIAL' : '天象';

      html += '<button type="button" class="codex-row' + (el.id === selectedCodexId ? ' is-selected' : '') + '" data-el="' + el.id + '">'
        + '<span class="row-idx">' + String(globalIdx).padStart(2, '0') + '</span>'
        + '<span class="row-dot" style="' + sphereCss(el) + '"></span>'
        + '<span class="row-name">' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh)
        + ' <span style="opacity:0.5;font-size:12px;margin-left:4px;">' + escapeHtml(lang === 'en' ? el.nameZh : el.nameEn) + '</span></span>'
        + '<span class="row-verse">' + escapeHtml(lang === 'en' ? el.descriptionEn : el.descriptionZh) + '</span>'
        + '<span class="row-tag">' + escapeHtml(roleTag) + '</span>'
        + '</button>';
    });
    ledger.innerHTML = html;
    renderSpecimenNote();
  }

  function renderSpecimenNote() {
    const box = $('specimen-note');
    if (!box) return;
    const el = DATA.ELEMENT_BY_ID[selectedCodexId] || DATA.ELEMENTS[0];
    const producedBy = DATA.RECIPES_BY_RESULT[el.id] || [];
    const usedIn = (DATA.RECIPES_USING[el.id] || []).slice(0, 5);

    const tierMeta = 'TIER 0' + el.tier + '  ·  ' + (lang === 'en' ? el.vfx.labelEn.toUpperCase() : el.vfx.labelZh)
      + (el.scenery ? '  ·  ' + (lang === 'en' ? el.scenery.en.toUpperCase() : el.scenery.zh) : '');

    let derivHtml = '';
    if (!producedBy.length) {
      derivHtml += '<div class="derivation-line"><span style="color:var(--muted);">'
        + (lang === 'en' ? 'Primordial Base Element — present from the beginning' : '先天四象之一 —— 自初始空环即伴随左右')
        + '</span></div>';
    } else {
      producedBy.forEach(function (r) {
        derivHtml += '<div class="derivation-line">'
          + '<span>' + escapeHtml(elName(r.a) + ' + ' + elName(r.b) + '  →  ' + elName(r.result)) + '</span>'
          + '<button type="button" class="quiet-action" data-try-a="' + r.a + '" data-try-b="' + r.b + '">'
          + (lang === 'en' ? 'Fuse ↑' : '试配 ↑')
          + '</button>'
          + '</div>';
      });
    }

    if (usedIn.length) {
      derivHtml += '<div class="eyebrow" style="margin-top:18px;">' + (lang === 'en' ? 'DERIVATIONS' : '衍生演化') + '</div>';
      usedIn.forEach(function (r) {
        derivHtml += '<div class="derivation-line">'
          + '<span>' + escapeHtml(elName(r.a) + ' + ' + elName(r.b) + '  →  ' + elName(r.result)) + '</span>'
          + '<button type="button" class="quiet-action" data-try-a="' + r.a + '" data-try-b="' + r.b + '">'
          + (lang === 'en' ? 'Fuse ↑' : '试配 ↑')
          + '</button>'
          + '</div>';
      });
    }

    box.innerHTML = '<div class="specimen-head">'
      + '<div class="specimen-sphere" style="' + sphereCss(el) + '"></div>'
      + '<div>'
      + '<h3 class="specimen-title">' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh) + '</h3>'
      + '<div class="specimen-sub">' + escapeHtml(tierMeta) + '</div>'
      + '</div>'
      + '</div>'
      + '<p class="specimen-verse">' + escapeHtml(lang === 'en' ? el.descriptionEn : el.descriptionZh) + '</p>'
      + '<p class="specimen-oracle">“' + escapeHtml(el.hintClueZh) + '”</p>'
      + '<div class="eyebrow" style="margin-bottom:6px;">' + (lang === 'en' ? 'SYNTHESIS FORMULA' : '成器之法') + '</div>'
      + '<div class="specimen-derivations">' + derivHtml + '</div>';
  }

  /* =========================================================
     Slide-Over Index Drawer, Lightbox & Film Modal
     ========================================================= */
  function toggleDrawer(force) {
    const drawer = $('index-drawer');
    const backdrop = $('index-backdrop');
    if (!drawer || !backdrop) return;
    const open = typeof force === 'boolean' ? force : !drawer.classList.contains('is-open');
    drawer.classList.toggle('is-open', open);
    backdrop.classList.toggle('is-open', open);
  }

  function openLightbox(idx) {
    lightboxIndex = (idx + DATA.SCREENSHOTS.length) % DATA.SCREENSHOTS.length;
    const shot = DATA.SCREENSHOTS[lightboxIndex];
    const modal = $('lightbox-modal');
    if (!modal || !shot) return;
    $('lightbox-img').src = shot.src;
    $('lightbox-img').alt = lang === 'en' ? shot.titleEn : shot.titleZh;
    $('lightbox-title').textContent = '0' + (lightboxIndex + 1) + ' / 0' + DATA.SCREENSHOTS.length + '  —  ' + (lang === 'en' ? shot.titleEn : shot.titleZh);
    $('lightbox-caption').textContent = lang === 'en' ? shot.captionEn : shot.captionZh;
    modal.classList.add('is-open');
  }

  function closeLightbox() {
    const modal = $('lightbox-modal');
    if (modal) modal.classList.remove('is-open');
  }

  function openVideoModal() {
    const modal = $('video-modal');
    const video = $('promo-video');
    if (!modal || !video) return;
    modal.classList.add('is-open');
    if (!video.getAttribute('src')) {
      video.setAttribute('src', video.getAttribute('data-src'));
    }
    video.play().catch(function () {});
  }

  function closeVideoModal() {
    const modal = $('video-modal');
    const video = $('promo-video');
    if (video) video.pause();
    if (modal) modal.classList.remove('is-open');
  }

  /* =========================================================
     Bilingual Switcher (ZH / EN)
     ========================================================= */
  function applyLanguage() {
    document.documentElement.lang = lang === 'en' ? 'en' : 'zh-CN';
    const nodes = document.querySelectorAll('[data-zh][data-en]');
    for (let i = 0; i < nodes.length; i++) {
      const el = nodes[i];
      el.textContent = el.getAttribute(lang === 'en' ? 'data-en' : 'data-zh');
    }
    const searchInput = $('codex-search');
    if (searchInput) {
      searchInput.placeholder = lang === 'en'
        ? 'Search 40 elements, English / Chinese names, or landmarks…'
        : '检索四十物象、英文名或山海风物（如 雷电 / 彩虹 / Star）…';
    }
    const langBtn = $('btn-lang');
    if (langBtn) langBtn.textContent = lang === 'en' ? '中文' : 'EN';

    const soundBtn = $('btn-sound');
    if (soundBtn && audio) {
      soundBtn.textContent = audio.enabled
        ? (lang === 'en' ? 'Sound: On' : '声音 · 已启')
        : (lang === 'en' ? 'Enable Sound' : '开启声音');
    }

    if (wb) wb.setLang(lang);
    applyTheaterChapter(activeTheaterIdx);
    renderCodexTabs();
    renderCodexLedger();
    computeScrollScene(curScrollY);
  }

  /* =========================================================
     Bootstrap
     ========================================================= */
  function init() {
    audio = new global.GenesisAudio();
    const wbCanvas = $('workbench-canvas');
    if (wbCanvas) {
      wb = new global.GenesisWorkbench(wbCanvas, audio, {
        onStateChange: syncWorkbenchUI
      });
    }

    initTheaterDOM();
    renderCodexTabs();
    renderCodexLedger();
    startScrollEngine();

    // Sound toggle (starts muted!)
    if ($('btn-sound')) {
      $('btn-sound').addEventListener('click', function () {
        const on = audio.toggle();
        $('btn-sound').classList.toggle('is-active', on);
        $('btn-sound').textContent = on
          ? (lang === 'en' ? 'Sound: On' : '声音 · 已启')
          : (lang === 'en' ? 'Enable Sound' : '开启声音');
      });
    }

    if ($('btn-demo')) {
      $('btn-demo').addEventListener('click', function () {
        if (wb) wb.startDemo();
      });
    }

    if ($('btn-oracle-run')) {
      $('btn-oracle-run').addEventListener('click', function () {
        if (wb) wb.applyOracleStep();
      });
    }

    if ($('btn-inject-selected')) {
      $('btn-inject-selected').addEventListener('click', function () {
        if (wb) wb.injectSelected();
      });
    }

    if ($('btn-reset')) {
      $('btn-reset').addEventListener('click', function () {
        if (wb) wb.resetProgress();
      });
    }

    if ($('btn-lang')) {
      $('btn-lang').addEventListener('click', function () {
        lang = lang === 'zh' ? 'en' : 'zh';
        applyLanguage();
      });
    }

    if ($('btn-index-open')) {
      $('btn-index-open').addEventListener('click', function () { toggleDrawer(true); });
    }
    if ($('btn-index-close')) {
      $('btn-index-close').addEventListener('click', function () { toggleDrawer(false); });
    }
    if ($('index-backdrop')) {
      $('index-backdrop').addEventListener('click', function () { toggleDrawer(false); });
    }

    document.addEventListener('click', function (e) {
      const drawerJump = e.target.closest('[data-drawer-close]');
      if (drawerJump) {
        toggleDrawer(false);
      }

      const quick = e.target.closest('[data-quick-a]');
      if (quick && wb) {
        wb.triggerQuickRecipe(
          quick.getAttribute('data-quick-a'),
          quick.getAttribute('data-quick-b'),
          quick.getAttribute('data-quick-inject') === '1'
        );
        return;
      }

      const spawnBtn = e.target.closest('[data-spawn]');
      if (spawnBtn && wb) {
        wb.spawnElement(spawnBtn.getAttribute('data-spawn'));
        return;
      }

      const theaterJump = e.target.closest('[data-theater-jump]');
      if (theaterJump) {
        const idx = parseInt(theaterJump.getAttribute('data-theater-jump'), 10) || 0;
        const track = $('evolution');
        if (track) {
          const span = Math.max(track.offsetHeight - global.innerHeight, 1);
          const y = track.offsetTop + (idx / (THEATER_CHAPTERS.length - 1)) * span;
          global.scrollTo({ top: y, behavior: 'smooth' });
        }
        return;
      }

      if (e.target.closest('#theater-viewport')) {
        const ch = THEATER_CHAPTERS[activeTheaterIdx] || THEATER_CHAPTERS[0];
        openLightbox(ch.shotIdx);
        return;
      }

      const catBtn = e.target.closest('[data-cat]');
      if (catBtn) {
        activeCodexCategory = catBtn.getAttribute('data-cat');
        renderCodexTabs();
        renderCodexLedger();
        return;
      }

      const rowBtn = e.target.closest('[data-el]');
      if (rowBtn) {
        selectedCodexId = rowBtn.getAttribute('data-el');
        renderCodexLedger();
        return;
      }

      const tryBtn = e.target.closest('[data-try-a]');
      if (tryBtn && wb) {
        wb.triggerQuickRecipe(tryBtn.getAttribute('data-try-a'), tryBtn.getAttribute('data-try-b'), false);
        const bench = $('workbench');
        if (bench) bench.scrollIntoView({ behavior: 'smooth', block: 'start' });
        return;
      }

      if (e.target.closest('[data-open-video]')) {
        toggleDrawer(false);
        openVideoModal();
        return;
      }
    });

    if ($('codex-search')) {
      $('codex-search').addEventListener('input', function (e) {
        codexQuery = e.target.value;
        renderCodexLedger();
      });
    }

    if ($('lightbox-close')) $('lightbox-close').addEventListener('click', closeLightbox);
    if ($('lightbox-prev')) $('lightbox-prev').addEventListener('click', function () { openLightbox(lightboxIndex - 1); });
    if ($('lightbox-next')) $('lightbox-next').addEventListener('click', function () { openLightbox(lightboxIndex + 1); });
    if ($('lightbox-modal')) {
      $('lightbox-modal').addEventListener('click', function (e) {
        if (e.target === $('lightbox-modal')) closeLightbox();
      });
    }

    if ($('video-close')) $('video-close').addEventListener('click', closeVideoModal);
    if ($('video-modal')) {
      $('video-modal').addEventListener('click', function (e) {
        if (e.target === $('video-modal')) closeVideoModal();
      });
    }

    document.addEventListener('keydown', function (e) {
      const lbOpen = $('lightbox-modal') && $('lightbox-modal').classList.contains('is-open');
      const vidOpen = $('video-modal') && $('video-modal').classList.contains('is-open');
      if (e.key === 'Escape') {
        toggleDrawer(false);
        if (lbOpen) closeLightbox();
        if (vidOpen) closeVideoModal();
      } else if (lbOpen && e.key === 'ArrowLeft') {
        openLightbox(lightboxIndex - 1);
      } else if (lbOpen && e.key === 'ArrowRight') {
        openLightbox(lightboxIndex + 1);
      }
    });

    applyLanguage();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})(window);
