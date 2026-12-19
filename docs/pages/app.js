/* Genesis Lab — Page Controller (Ambient Stars, Workbench HUD, 8-Stage Timeline, 40-Element Codex, Lightbox, Video Modal, Bilingual) */
(function (global) {
  'use strict';

  const DATA = global.GENESIS_DATA;
  let lang = 'zh';
  let activeTimelineIdx = 0;
  let activeCodexCategory = 'all';
  let codexSearchQuery = '';
  let selectedCodexId = 'water';
  let lightboxIndex = 0;
  let wb = null;
  let audio = null;
  let latestWbState = null;

  function $(id) {
    return document.getElementById(id);
  }

  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function elName(id) {
    const el = DATA.ELEMENT_BY_ID[id];
    if (!el) return id;
    return lang === 'en' ? el.nameEn : el.nameZh;
  }

  function gemStyle(el) {
    return 'background: radial-gradient(circle at 30% 30%, #fff 0%, ' + el.accentColor + ' 32%, ' + el.primaryColor + ' 82%, #091224 100%); color: ' + el.accentColor + ';';
  }

  /* =========================================================
     Ambient Background Starfield Canvas
     ========================================================= */
  function initAmbientStars() {
    const canvas = $('ambient-stars');
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    let w = 0, h = 0;
    const stars = [];
    for (let i = 0; i < 85; i++) {
      stars.push({
        x: Math.random(),
        y: Math.random(),
        r: 0.6 + Math.random() * 1.4,
        phase: Math.random() * Math.PI * 2,
        speed: 0.4 + Math.random() * 1.4,
        color: Math.random() < 0.25 ? '#F3C46B' : Math.random() < 0.5 ? '#6DF7EF' : '#DCE9FF'
      });
    }

    function resize() {
      w = global.innerWidth;
      h = global.innerHeight;
      const dpr = Math.min(global.devicePixelRatio || 1, 2);
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }

    resize();
    global.addEventListener('resize', resize);

    function frame(ts) {
      const t = ts * 0.001;
      ctx.clearRect(0, 0, w, h);
      for (let i = 0; i < stars.length; i++) {
        const s = stars[i];
        const a = 0.22 + 0.55 * (0.5 + 0.5 * Math.sin(t * s.speed + s.phase));
        ctx.globalAlpha = a;
        ctx.fillStyle = s.color;
        ctx.beginPath();
        ctx.arc(s.x * w, s.y * h, s.r, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.globalAlpha = 1;
      global.requestAnimationFrame(frame);
    }
    global.requestAnimationFrame(frame);
  }

  /* =========================================================
     Workbench HUD Synchronization
     ========================================================= */
  function syncWorkbenchUI(state) {
    latestWbState = state;
    const stage = DATA.WORLD_STAGES[state.worldStage] || DATA.WORLD_STAGES[0];

    const stageNameEl = $('wb-stage-name');
    if (stageNameEl) {
      stageNameEl.textContent = (lang === 'en' ? 'Evolution · ' + stage.titleEn : '创世演化 · ' + stage.titleZh);
    }
    const stagePill = $('wb-stage-pill');
    if (stagePill) {
      stagePill.textContent = (lang === 'en' ? 'Stage ' : '阶段 ') + (stage.index + 1) + ' / 8';
    }
    const discPill = $('wb-discovered-pill');
    if (discPill) {
      discPill.textContent = (lang === 'en' ? 'Discovered ' : '已发现 ') + state.discovered.size + ' / 40';
    }
    const sceneryPill = $('wb-scenery-pill');
    if (sceneryPill) {
      sceneryPill.textContent = (lang === 'en' ? 'Scenery ' : '风景 ') + state.bonusEffects.size + ' / 15';
    }

    const demoBtn = $('btn-demo');
    if (demoBtn) {
      if (state.isDemo) {
        demoBtn.textContent = (lang === 'en' ? '⏹ Exit Demo' : '⏹ 退出演示') + (state.demoStepLabel ? ' (' + state.demoStepLabel + ')' : '');
      } else {
        demoBtn.textContent = lang === 'en' ? '▶ 30s Auto Genesis Demo' : '▶ 30s 自动创世演示';
      }
    }

    // Selected orb Inject button
    const injectBtn = $('btn-inject-selected');
    if (injectBtn) {
      const selOrb = state.orbs.find(function (o) { return o.uid === state.selectedOrbId; });
      if (selOrb && !state.isDemo) {
        const el = DATA.ELEMENT_BY_ID[selOrb.elementId];
        injectBtn.disabled = false;
        injectBtn.textContent = lang === 'en'
          ? '✦ Inject ' + el.nameEn + ' into World'
          : '✦ 将「' + el.nameZh + '」投入世界';
      } else {
        injectBtn.disabled = true;
        injectBtn.textContent = lang === 'en' ? 'Select an orb to Inject' : '点选元素球后可投入世界';
      }
    }

    // Oracle Hint Panel
    const oracleText = $('oracle-text');
    const oracleBtn = $('btn-oracle-run');
    if (oracleText) {
      const hint = DATA.computeOracleHint(state.discovered, state.worldStage);
      if (hint.type === 'inject') {
        oracleText.textContent = lang === 'en'
          ? 'Next Milestone: Drag or inject “' + elName(hint.targetId) + '” into the pedestal core to awaken Stage ' + (hint.stage.index + 1) + ' (' + hint.stage.titleEn + ').'
          : '下一里程碑：将「' + elName(hint.targetId) + '」拖入中央星盘（或点击投入），即可唤醒阶段 ' + (hint.stage.index + 1) + '「' + hint.stage.titleZh + '」。';
        if (oracleBtn) {
          oracleBtn.textContent = lang === 'en' ? '✦ Inject Now' : '✦ 帮我投入';
          oracleBtn.disabled = state.isDemo;
        }
      } else if (hint.type === 'craft') {
        const r = hint.recipe;
        const targetEl = DATA.ELEMENT_BY_ID[r.result];
        oracleText.textContent = lang === 'en'
          ? 'Oracle Recipe: Combine ' + elName(r.a) + ' + ' + elName(r.b) + ' → ' + elName(r.result) + ' (' + targetEl.descriptionEn + ')'
          : '神谕配方：融合「' + elName(r.a) + '」+「' + elName(r.b) + '」→「' + elName(r.result) + '」——' + targetEl.hintClueZh;
        if (oracleBtn) {
          oracleBtn.textContent = lang === 'en' ? '✦ Run Oracle Step' : '✦ 一键执行此步';
          oracleBtn.disabled = state.isDemo;
        }
      } else {
        oracleText.textContent = lang === 'en'
          ? 'All 40 elements and all 8 world stages are complete! Continue lighting bonus sceneries or replay the 30s Demo.'
          : '全部 40 种元素与 8 阶段创世均已圆满！可继续点亮风景或重播 30s 创世演示。';
        if (oracleBtn) {
          oracleBtn.textContent = lang === 'en' ? '✦ Complete' : '✦ 已圆满';
          oracleBtn.disabled = true;
        }
      }
    }

    // Element Palette Spawner
    const paletteEl = $('wb-palette');
    const orbCountEl = $('wb-orb-count');
    if (orbCountEl) {
      orbCountEl.textContent = (lang === 'en' ? 'On Bench ' : '台面 ') + state.orbs.length + ' / 8';
    }
    if (paletteEl) {
      const ids = Array.from(state.discovered);
      let html = '';
      for (let i = 0; i < ids.length; i++) {
        const el = DATA.ELEMENT_BY_ID[ids[i]];
        if (!el) continue;
        const mark = el.isMilestone ? ' ★' : el.bonusWorldEffect ? ' ✦' : '';
        html += '<button type="button" class="elem-chip' + (el.isMilestone ? ' is-milestone' : '') + '" data-spawn="' + el.id + '" title="' + escapeHtml(lang === 'en' ? 'Spawn ' + el.nameEn : '取出「' + el.nameZh + '」放到台面') + '">'
          + '<span class="gem-dot" style="' + gemStyle(el) + '"></span>'
          + '<span>' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh) + mark + '</span>'
          + '</button>';
      }
      paletteEl.innerHTML = html;
    }

    // History Feed
    const histEl = $('wb-history');
    if (histEl) {
      if (!state.history.length) {
        histEl.innerHTML = '<div class="console-sub" style="padding:8px 4px;">'
          + escapeHtml(lang === 'en'
            ? 'Drag or click two orbs on the pedestal to begin your first synthesis…'
            : '在左侧台座拖拽或依次点选两颗元素球，开启你的第一次创世合成……')
          + '</div>';
      } else {
        let hHtml = '';
        const list = state.history.slice(0, 8);
        for (let i = 0; i < list.length; i++) {
          const item = list[i];
          const resEl = DATA.ELEMENT_BY_ID[item.result];
          hHtml += '<div class="history-row">'
            + '<div class="history-eq">'
            + '<span>' + escapeHtml(elName(item.a)) + '</span>'
            + '<span style="color:var(--text-muted)">+</span>'
            + '<span>' + escapeHtml(elName(item.b)) + '</span>'
            + '<span style="color:var(--text-muted)">→</span>'
            + '<span class="gem-dot" style="width:10px;height:10px;' + gemStyle(resEl) + '"></span>'
            + '<span class="history-res">' + escapeHtml(elName(item.result)) + '</span>'
            + '</div>'
            + (item.firstDiscovery ? '<span class="history-new">' + (lang === 'en' ? 'NEW' : '首发现') + '</span>' : '')
            + '</div>';
        }
        histEl.innerHTML = hHtml;
      }
    }

    // Update timeline reached badges
    renderTimelineTrack();
  }

  /* =========================================================
     8-Stage Interactive World Evolution Timeline
     ========================================================= */
  function renderTimelineTrack() {
    const track = $('timeline-track');
    if (!track) return;
    const currentStage = latestWbState ? latestWbState.worldStage : 0;
    let html = '';
    DATA.WORLD_STAGES.forEach(function (st, idx) {
      const active = idx === activeTimelineIdx ? ' is-active' : '';
      const reached = idx <= currentStage ? ' is-reached' : '';
      html += '<button type="button" class="stage-node' + active + reached + '" data-stage="' + idx + '">'
        + '<span class="stage-orb">' + escapeHtml(lang === 'en' ? (idx + 1) : st.shortZh) + '</span>'
        + '<span class="stage-node-label">' + escapeHtml(lang === 'en' ? st.shortEn : st.titleZh) + '</span>'
        + '</button>';
    });
    track.innerHTML = html;
    renderTimelineDetail();
  }

  function renderTimelineDetail() {
    const box = $('stage-detail');
    if (!box) return;
    const st = DATA.WORLD_STAGES[activeTimelineIdx] || DATA.WORLD_STAGES[0];
    const injEl = st.injectionId ? DATA.ELEMENT_BY_ID[st.injectionId] : null;
    const recipes = lang === 'en' ? st.recipesEn : st.recipesZh;

    let rHtml = '';
    for (let i = 0; i < recipes.length; i++) {
      rHtml += '<div class="stage-recipe-pill">' + escapeHtml(recipes[i]) + '</div>';
    }

    const injTag = injEl
      ? '<span class="pill pill-gold">★ ' + (lang === 'en' ? 'Inject: ' + injEl.nameEn : '投入里程碑：' + injEl.nameZh) + '</span>'
      : '<span class="pill pill-cyan">' + (lang === 'en' ? 'Initial State' : '初始起点') + '</span>';

    box.innerHTML = '<div>'
      + '<div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:10px;">'
      + '<span class="pill">' + (lang === 'en' ? 'Stage ' : '阶段 ') + (st.index + 1) + ' / 8</span>'
      + injTag
      + '</div>'
      + '<h3 class="stage-detail-title">' + escapeHtml(lang === 'en' ? st.titleEn : st.titleZh) + '</h3>'
      + '<p class="stage-detail-desc">' + escapeHtml(lang === 'en' ? st.descEn : st.descZh) + '</p>'
      + '<button type="button" class="btn btn-gold btn-sm" id="btn-preview-stage" data-preview-stage="' + st.index + '">'
      + (lang === 'en' ? '✦ Preview This Stage on Workbench ↑' : '✦ 在上方实验台实时预览此阶段 ↑')
      + '</button>'
      + '</div>'
      + '<div class="stage-recipes">'
      + '<div class="console-sub" style="margin-bottom:2px;">' + (lang === 'en' ? 'AUTHENTIC RECIPE CHAIN' : '真实主线配方链') + '</div>'
      + rHtml
      + '</div>';
  }

  /* =========================================================
     Searchable 40-Element Codex Preview
     ========================================================= */
  function renderCodexFilters() {
    const wrap = $('codex-filters');
    if (!wrap) return;
    let html = '';
    DATA.CATEGORIES.forEach(function (cat) {
      const count = cat.id === 'all'
        ? DATA.ELEMENTS.length
        : DATA.ELEMENTS.filter(function (e) { return e.category === cat.id; }).length;
      html += '<button type="button" class="filter-tab' + (activeCodexCategory === cat.id ? ' is-active' : '') + '" data-cat="' + cat.id + '">'
        + escapeHtml(lang === 'en' ? cat.en : cat.zh) + ' · ' + count
        + '</button>';
    });
    wrap.innerHTML = html;
  }

  function renderCodexGrid() {
    const grid = $('codex-grid');
    if (!grid) return;
    const q = codexSearchQuery.trim().toLowerCase();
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
      grid.innerHTML = '<div class="console-sub" style="grid-column:1/-1;padding:24px;text-align:center;">'
        + (lang === 'en' ? 'No matching elements found.' : '未找到匹配的元素，试试搜索「雷电」「彩虹」或「星海」。')
        + '</div>';
      return;
    }

    if (!list.some(function (e) { return e.id === selectedCodexId; })) {
      selectedCodexId = list[0].id;
    }

    let html = '';
    list.forEach(function (el) {
      const mark = el.isMilestone ? '★' : el.bonusWorldEffect ? '✦' : el.vfx.tier === 'weather' ? '⚡' : '';
      html += '<button type="button" class="codex-card' + (el.id === selectedCodexId ? ' is-selected' : '') + '" data-el="' + el.id + '">'
        + '<span class="codex-gem" style="' + gemStyle(el) + '"></span>'
        + '<span class="codex-meta">'
        + '<span class="codex-name-row">'
        + '<span class="codex-name">' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh) + '</span>'
        + (mark ? '<span class="codex-mark">' + mark + '</span>' : '')
        + '</span>'
        + '<span class="codex-en">' + escapeHtml(lang === 'en' ? el.nameZh : el.nameEn) + '</span>'
        + '</span>'
        + '</button>';
    });
    grid.innerHTML = html;
    renderCodexDetail();
  }

  function renderCodexDetail() {
    const panel = $('codex-detail');
    if (!panel) return;
    const el = DATA.ELEMENT_BY_ID[selectedCodexId] || DATA.ELEMENTS[0];
    const producedBy = DATA.RECIPES_BY_RESULT[el.id] || [];
    const usedIn = (DATA.RECIPES_USING[el.id] || []).slice(0, 6);

    let badges = '<span class="pill">Tier ' + el.tier + '</span>';
    badges += '<span class="pill pill-cyan">' + escapeHtml(lang === 'en' ? el.vfx.labelEn : el.vfx.labelZh) + '</span>';
    if (el.isMilestone) {
      badges += '<span class="pill pill-gold">★ ' + (lang === 'en' ? 'Genesis Milestone' : '主线创世元素') + '</span>';
    }
    if (el.scenery) {
      badges += '<span class="pill pill-cyan">✦ ' + escapeHtml(lang === 'en' ? 'Scenery: ' + el.scenery.en : '点亮风景：' + el.scenery.zh) + '</span>';
    }

    let prodHtml = '';
    if (!producedBy.length) {
      prodHtml = '<div class="console-sub">' + (lang === 'en' ? 'One of the 4 primordial base elements.' : '初始四大基础元素之一，可直接从实验台取出。') + '</div>';
    } else {
      prodHtml = '<div class="recipe-list">';
      producedBy.forEach(function (r) {
        const tag = r.isPrimary ? (lang === 'en' ? 'Primary' : '主线') : (lang === 'en' ? 'Alt' : '替代');
        prodHtml += '<div class="recipe-item">'
          + '<span>' + escapeHtml(elName(r.a) + ' + ' + elName(r.b) + ' → ' + elName(r.result))
          + ' <span style="color:var(--text-muted);font-size:11px;">(' + tag + ')</span></span>'
          + '<button type="button" data-try-a="' + r.a + '" data-try-b="' + r.b + '">' + (lang === 'en' ? 'Try ↑' : '实验台试配 ↑') + '</button>'
          + '</div>';
      });
      prodHtml += '</div>';
    }

    let useHtml = '';
    if (usedIn.length) {
      useHtml = '<div class="recipe-section-label">' + (lang === 'en' ? 'Combines Into' : '可参与合成') + '</div><div class="recipe-list">';
      usedIn.forEach(function (r) {
        useHtml += '<div class="recipe-item">'
          + '<span>' + escapeHtml(elName(r.a) + ' + ' + elName(r.b) + ' → ') + '<strong style="color:var(--cyan);">' + escapeHtml(elName(r.result)) + '</strong></span>'
          + '<button type="button" data-try-a="' + r.a + '" data-try-b="' + r.b + '">' + (lang === 'en' ? 'Try ↑' : '试配 ↑') + '</button>'
          + '</div>';
      });
      useHtml += '</div>';
    }

    panel.innerHTML = '<div class="codex-detail-head">'
      + '<div class="codex-detail-gem" style="' + gemStyle(el) + '"></div>'
      + '<div>'
      + '<h3 class="codex-detail-name">' + escapeHtml(lang === 'en' ? el.nameEn : el.nameZh) + '</h3>'
      + '<div class="codex-detail-en">' + escapeHtml(lang === 'en' ? el.nameZh : el.nameEn) + ' · <span class="code-inline">' + escapeHtml(el.id) + '</span></div>'
      + '</div>'
      + '</div>'
      + '<p class="codex-detail-desc">' + escapeHtml(lang === 'en' ? el.descriptionEn : el.descriptionZh) + '</p>'
      + '<div class="codex-detail-clue">✦ ' + (lang === 'en' ? 'Oracle Clue: ' : '神谕诗签：') + escapeHtml(el.hintClueZh) + '</div>'
      + '<div class="codex-badges">' + badges + '</div>'
      + '<div class="recipe-section-label">' + (lang === 'en' ? 'Synthesis Recipes' : '合成配方') + '</div>'
      + prodHtml
      + useHtml;
  }

  /* =========================================================
     Screenshot Gallery & Lightbox
     ========================================================= */
  function renderGallery() {
    const grid = $('gallery-grid');
    if (!grid) return;
    let html = '';
    DATA.SCREENSHOTS.forEach(function (shot, idx) {
      html += '<article class="shot-card" tabindex="0" role="button" data-shot-idx="' + idx + '">'
        + '<div class="shot-media">'
        + '<img src="' + shot.src + '" alt="' + escapeHtml(lang === 'en' ? shot.titleEn : shot.titleZh) + '">'
        + '<span class="shot-tag">' + escapeHtml(lang === 'en' ? shot.tagEn : shot.tagZh) + '</span>'
        + '</div>'
        + '<div class="shot-body">'
        + '<h3 class="shot-title">' + escapeHtml(lang === 'en' ? shot.titleEn : shot.titleZh) + '</h3>'
        + '<p class="shot-caption">' + escapeHtml(lang === 'en' ? shot.captionEn : shot.captionZh) + '</p>'
        + '</div>'
        + '</article>';
    });
    grid.innerHTML = html;
  }

  function openLightbox(idx) {
    lightboxIndex = (idx + DATA.SCREENSHOTS.length) % DATA.SCREENSHOTS.length;
    const shot = DATA.SCREENSHOTS[lightboxIndex];
    const modal = $('lightbox-modal');
    if (!modal || !shot) return;
    $('lightbox-img').src = shot.src;
    $('lightbox-img').alt = lang === 'en' ? shot.titleEn : shot.titleZh;
    $('lightbox-title').textContent = (lightboxIndex + 1) + ' / ' + DATA.SCREENSHOTS.length + ' · ' + (lang === 'en' ? shot.titleEn : shot.titleZh);
    $('lightbox-caption').textContent = lang === 'en' ? shot.captionEn : shot.captionZh;
    modal.classList.add('is-open');
    document.body.style.overflow = 'hidden';
  }

  function closeLightbox() {
    const modal = $('lightbox-modal');
    if (modal) modal.classList.remove('is-open');
    document.body.style.overflow = '';
  }

  /* =========================================================
     Video Modal Player
     ========================================================= */
  function openVideoModal() {
    const modal = $('video-modal');
    const video = $('promo-video');
    if (!modal || !video) return;
    modal.classList.add('is-open');
    document.body.style.overflow = 'hidden';
    if (!video.getAttribute('src')) {
      video.setAttribute('src', video.getAttribute('data-src'));
    }
    video.play().catch(function () {});
  }

  function closeVideoModal() {
    const modal = $('video-modal');
    const video = $('promo-video');
    if (video) {
      video.pause();
    }
    if (modal) modal.classList.remove('is-open');
    document.body.style.overflow = '';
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
        ? 'Search 40 elements, recipes, sceneries…'
        : '搜索 40 种元素、英文名或风景（如 雷电 / 彩虹 / Star）…';
    }
    const langBtn = $('btn-lang');
    if (langBtn) {
      langBtn.textContent = lang === 'en' ? '中文' : 'EN';
    }
    const soundBtn = $('btn-sound');
    if (soundBtn && audio) {
      soundBtn.textContent = audio.enabled
        ? (lang === 'en' ? '🔊 Sound: ON' : '🔊 音效 · 开')
        : (lang === 'en' ? '🔇 Sound: OFF' : '🔇 音效 · 关');
    }

    if (wb) wb.setLang(lang);
    renderTimelineTrack();
    renderCodexFilters();
    renderCodexGrid();
    renderGallery();
  }

  /* =========================================================
     Bootstrap
     ========================================================= */
  function init() {
    initAmbientStars();

    audio = new global.GenesisAudio();
    const wbCanvas = $('workbench-canvas');
    if (wbCanvas) {
      wb = new global.GenesisWorkbench(wbCanvas, audio, {
        onStateChange: syncWorkbenchUI
      });
    }

    // Workbench Controls
    const soundBtn = $('btn-sound');
    if (soundBtn) {
      soundBtn.addEventListener('click', function () {
        const on = audio.toggle();
        soundBtn.textContent = on
          ? (lang === 'en' ? '🔊 Sound: ON' : '🔊 音效 · 开')
          : (lang === 'en' ? '🔇 Sound: OFF' : '🔇 音效 · 关');
        soundBtn.classList.toggle('btn-gold', on);
      });
    }

    const demoBtn = $('btn-demo');
    if (demoBtn) {
      demoBtn.addEventListener('click', function () {
        if (wb) wb.startDemo();
      });
    }

    const resetBtn = $('btn-reset');
    if (resetBtn) {
      resetBtn.addEventListener('click', function () {
        if (wb) wb.resetProgress();
      });
    }

    const clearBtn = $('btn-clear');
    if (clearBtn) {
      clearBtn.addEventListener('click', function () {
        if (wb) wb.clearTable();
      });
    }

    const injectBtn = $('btn-inject-selected');
    if (injectBtn) {
      injectBtn.addEventListener('click', function () {
        if (wb) wb.injectSelected();
      });
    }

    const oracleBtn = $('btn-oracle-run');
    if (oracleBtn) {
      oracleBtn.addEventListener('click', function () {
        if (wb) wb.applyOracleStep();
      });
    }

    // Quick spectacle chips
    document.addEventListener('click', function (e) {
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

      const stageBtn = e.target.closest('[data-stage]');
      if (stageBtn) {
        activeTimelineIdx = parseInt(stageBtn.getAttribute('data-stage'), 10) || 0;
        renderTimelineTrack();
        return;
      }

      const previewBtn = e.target.closest('[data-preview-stage]');
      if (previewBtn && wb) {
        const idx = parseInt(previewBtn.getAttribute('data-preview-stage'), 10) || 0;
        wb.previewStage(idx);
        const anchor = $('workbench');
        if (anchor) anchor.scrollIntoView({ behavior: 'smooth', block: 'start' });
        return;
      }

      const catBtn = e.target.closest('[data-cat]');
      if (catBtn) {
        activeCodexCategory = catBtn.getAttribute('data-cat');
        renderCodexFilters();
        renderCodexGrid();
        return;
      }

      const elCard = e.target.closest('[data-el]');
      if (elCard) {
        selectedCodexId = elCard.getAttribute('data-el');
        renderCodexGrid();
        return;
      }

      const tryBtn = e.target.closest('[data-try-a]');
      if (tryBtn && wb) {
        const a = tryBtn.getAttribute('data-try-a');
        const b = tryBtn.getAttribute('data-try-b');
        wb.triggerQuickRecipe(a, b, false);
        const anchor = $('workbench');
        if (anchor) anchor.scrollIntoView({ behavior: 'smooth', block: 'start' });
        return;
      }

      const shotCard = e.target.closest('[data-shot-idx]');
      if (shotCard) {
        openLightbox(parseInt(shotCard.getAttribute('data-shot-idx'), 10) || 0);
        return;
      }

      if (e.target.closest('[data-open-video]')) {
        openVideoModal();
        return;
      }
    });

    // Search input
    const searchInput = $('codex-search');
    if (searchInput) {
      searchInput.addEventListener('input', function () {
        codexSearchQuery = searchInput.value;
        renderCodexGrid();
      });
    }

    // Language toggle
    const langBtn = $('btn-lang');
    if (langBtn) {
      langBtn.addEventListener('click', function () {
        lang = lang === 'zh' ? 'en' : 'zh';
        applyLanguage();
      });
    }

    // Lightbox & Video modal controls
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
        if (lbOpen) closeLightbox();
        if (vidOpen) closeVideoModal();
      } else if (lbOpen && e.key === 'ArrowLeft') {
        openLightbox(lightboxIndex - 1);
      } else if (lbOpen && e.key === 'ArrowRight') {
        openLightbox(lightboxIndex + 1);
      } else if ((e.key === 'Enter' || e.key === ' ') && document.activeElement) {
        const shotCard = document.activeElement.closest && document.activeElement.closest('[data-shot-idx]');
        if (shotCard) {
          e.preventDefault();
          openLightbox(parseInt(shotCard.getAttribute('data-shot-idx'), 10) || 0);
        } else if (document.activeElement.hasAttribute && document.activeElement.hasAttribute('data-open-video')) {
          e.preventDefault();
          openVideoModal();
        }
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
