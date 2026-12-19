/* Genesis Lab — Authentic Game Catalog (synced from elements_recipes.json, GenesisModels.kt, CodexWindow.kt, GenesisSceneController.kt) */
(function (global) {
  'use strict';

  const BASE_IDS = ['water', 'fire', 'earth', 'wind'];

  const SCENERY_NAMES = {
    ocean_waves: { zh: '潮汐浪花', en: 'Tidal Waves' },
    volcano_embers: { zh: '火山余烬', en: 'Volcano Embers' },
    forest_grove: { zh: '海岛密林', en: 'Island Grove' },
    rainbow_arch: { zh: '雨后彩虹', en: 'Rainbow Arch' },
    crystal_cluster: { zh: '紫晶簇', en: 'Amethyst Cluster' },
    flower_meadow: { zh: '繁花草甸', en: 'Flower Meadow' },
    fish_school: { zh: '环岛鱼群', en: 'Orbiting Shoal' },
    creature_companion: { zh: '灵鹿相伴', en: 'Spirit Deer' },
    sun_halo: { zh: '日晕', en: 'Solar Halo' },
    moon_reflection: { zh: '月影', en: 'Lunar Reflection' },
    campfire_glow: { zh: '篝火微光', en: 'Campfire Glow' },
    lighthouse_beam: { zh: '灯塔光束', en: 'Lighthouse Beam' },
    city_skyline: { zh: '城邦天际线', en: 'City Skyline' },
    star_orbit: { zh: '星辰轨道', en: 'Starlight Orbit' },
    galaxy_orbit: { zh: '星系旋臂', en: 'Galactic Arms' }
  };

  const VFX_MAP = {
    lightning: { tier: 'weather', weather: 'lightning', labelZh: '天降雷电', labelEn: '3D Lightning' },
    storm: { tier: 'weather', weather: 'storm', labelZh: '风暴雷鸣', labelEn: 'Storm & Strike' },
    rain: { tier: 'weather', weather: 'rain', labelZh: '全屋雨幕', labelEn: 'Room Rain' },
    ice: { tier: 'weather', weather: 'snow', labelZh: '漫天飘雪', labelEn: 'Room Snow' },
    rainbow: { tier: 'weather', weather: 'rainbow', labelZh: '彩虹拱桥', labelEn: 'Rainbow Prism' },
    sun: { tier: 'weather', weather: 'sunburst', labelZh: '金色日照', labelEn: 'Sunburst Rays' },
    daynight: { tier: 'weather', weather: 'sunburst', labelZh: '晨昏流光', labelEn: 'Dawn & Dusk' },
    star: { tier: 'weather', weather: 'star_tease', labelZh: '星光掠影', labelEn: 'Starlight Tease' },
    galaxy: { tier: 'weather', weather: 'star_tease', labelZh: '星河微光', labelEn: 'Nebula Shimmer' },
    lava: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    volcano: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    campfire: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    ocean: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    crystal: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    plant: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    forest: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    life: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    creature: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    moon: { tier: 'iconic', weather: null, labelZh: '标志光柱', labelEn: 'Iconic Pillar' },
    cosmos: { tier: 'iconic', weather: null, labelZh: '创世光柱', labelEn: 'Genesis Pillar' }
  };

  const CATEGORIES = [
    { id: 'all', zh: '全部', en: 'All', tier: null },
    { id: 'base', zh: '基础', en: 'Base', tier: 0 },
    { id: 'nature', zh: '自然', en: 'Nature', tier: 1 },
    { id: 'ecology', zh: '生态', en: 'Ecology', tier: 2 },
    { id: 'life', zh: '生命', en: 'Life', tier: 3 },
    { id: 'cosmos', zh: '星海', en: 'Cosmos', tier: 4 }
  ];

  const WORLD_STAGES = [
    {
      index: 0,
      key: 'EMPTY',
      shortZh: '空',
      shortEn: 'Void',
      titleZh: '初始空环',
      titleEn: 'Void Pedestal',
      descZh: '炼金环静静发光，等待第一滴水。',
      descEn: 'The celestial astrolabe glows softly, waiting for the first drop of water.',
      injectionId: null,
      recipesZh: ['初始拥有：水、火、土、风'],
      recipesEn: ['Start with Water, Fire, Earth & Wind']
    },
    {
      index: 1,
      key: 'SEA',
      shortZh: '海',
      shortEn: 'Sea',
      titleZh: '沧海初生',
      titleEn: 'First Ocean',
      descZh: '海面铺开，涟漪沿着圆环荡漾。',
      descEn: 'A shimmering azure sea fills the brass ring with gentle ripples.',
      injectionId: 'water',
      recipesZh: ['直接取出「水」投入世界核心'],
      recipesEn: ['Inject Water directly into the world core']
    },
    {
      index: 2,
      key: 'ISLAND',
      shortZh: '岛',
      shortEn: 'Isle',
      titleZh: '岛屿升起',
      titleEn: 'Rising Island',
      descZh: '层层岩岸从海面升起。',
      descEn: 'Layered rocky cliffs and snow-dusted peaks emerge from the tides.',
      injectionId: 'island',
      recipesZh: ['水 + 土 → 泥土', '泥土 + 土 → 岛屿'],
      recipesEn: ['Water + Earth → Mud', 'Mud + Earth → Island']
    },
    {
      index: 3,
      key: 'RAIN',
      shortZh: '雨',
      shortEn: 'Rain',
      titleZh: '云雨降临',
      titleEn: 'Cloud & Rain',
      descZh: '云朵聚拢，细雨落在岛上。',
      descEn: 'Soft clouds gather overhead as cool rain nourishes the stone slopes.',
      injectionId: 'rain',
      recipesZh: ['水 + 火 → 蒸汽', '蒸汽 + 风 → 云', '云 + 水 → 雨'],
      recipesEn: ['Water + Fire → Steam', 'Steam + Wind → Cloud', 'Cloud + Water → Rain']
    },
    {
      index: 4,
      key: 'GREEN',
      shortZh: '林',
      shortEn: 'Flora',
      titleZh: '草木萌发',
      titleEn: 'Verdant Flora',
      descZh: '新绿覆满岛面，树群拔地而起。',
      descEn: 'Emerald canopies sprout across the hills as a clear stream winds down.',
      injectionId: 'plant',
      recipesZh: ['土 + 雨 → 植物'],
      recipesEn: ['Earth + Rain → Plant']
    },
    {
      index: 5,
      key: 'LIFE',
      shortZh: '灵',
      shortEn: 'Life',
      titleZh: '万物苏醒',
      titleEn: 'Awakening Life',
      descZh: '灵兽跃过林间，飞鸟绕岛盘旋。',
      descEn: 'A crystalline spirit deer bounds through the pines while seabirds circle above.',
      injectionId: 'life',
      recipesZh: ['植物 + 水 → 生命'],
      recipesEn: ['Plant + Water → Life']
    },
    {
      index: 6,
      key: 'VILLAGE',
      shortZh: '村',
      shortEn: 'Town',
      titleZh: '灯火人间',
      titleEn: 'Glowing Village',
      descZh: '木屋亮起暖光，灯塔照向远海。',
      descEn: 'Warm hearth smoke rises from timber cottages, bridges span the brook, and a harbor beacon shines.',
      injectionId: 'village',
      recipesZh: ['生命 + 土 → 旅者', '旅者 + 岛屿 → 村落'],
      recipesEn: ['Life + Earth → Traveler', 'Traveler + Island → Village']
    },
    {
      index: 7,
      key: 'COSMOS',
      shortZh: '星',
      shortEn: 'Stars',
      titleZh: '创世星海',
      titleEn: 'Cosmic Finale',
      descZh: '世界最初一无所有，直到你伸出了手。',
      descEn: 'The world began with nothing—until you reached out your hand.',
      injectionId: 'cosmos',
      recipesZh: ['火 + 火 → 星辰', '星辰 + 星辰 → 星系', '星系 + 村落 → 创世宇宙'],
      recipesEn: ['Fire + Fire → Star', 'Star + Star → Galaxy', 'Galaxy + Village → Cosmos']
    }
  ];

  const MILESTONES = ['water', 'island', 'rain', 'plant', 'life', 'village', 'cosmos'];

  const ELEMENTS = [
    { id: 'water', nameZh: '水', nameEn: 'Water', tier: 0, category: 'base', primaryColor: '#198BEE', accentColor: '#92F9FF', emissive: false, descriptionZh: '一滴湛蓝，藏着整片潮汐。', descriptionEn: 'A single cerulean drop holding an entire tide.', hintClueZh: '让第一圈涟漪在空环里醒来。', bonusWorldEffect: null },
    { id: 'fire', nameZh: '火', nameEn: 'Fire', tier: 0, category: 'base', primaryColor: '#F34B26', accentColor: '#FFDA58', emissive: true, descriptionZh: '一簇金红在晶心里跃动。', descriptionEn: 'A golden ember pulsing inside a faceted core.', hintClueZh: '掌心最暖的那束光正等着你。', bonusWorldEffect: null },
    { id: 'earth', nameZh: '土', nameEn: 'Earth', tier: 0, category: 'base', primaryColor: '#996044', accentColor: '#EDBC76', emissive: false, descriptionZh: '赭色的层纹封存着山脉的年轮。', descriptionEn: 'Ochre strata preserving the rings of ancient mountains.', hintClueZh: '寻一粒能托起万物的厚重微尘。', bonusWorldEffect: null },
    { id: 'wind', nameZh: '风', nameEn: 'Wind', tier: 0, category: 'base', primaryColor: '#42DDB2', accentColor: '#EDFFF0', emissive: false, descriptionZh: '淡青的旋涡托起一片轻羽。', descriptionEn: 'A jade spiral lifting an unseen breeze.', hintClueZh: '循着看不见的气流去找它。', bonusWorldEffect: null },

    { id: 'mud', nameZh: '泥土', nameEn: 'Mud', tier: 1, category: 'nature', primaryColor: '#874839', accentColor: '#D89564', emissive: false, descriptionZh: '湿润的褐色里藏着新岸的轮廓。', descriptionEn: 'Damp umber clay concealing the shape of a new shore.', hintClueZh: '让清澈的波光浸透干燥的地面。', bonusWorldEffect: null },
    { id: 'lava', nameZh: '熔岩', nameEn: 'Lava', tier: 1, category: 'nature', primaryColor: '#D62B17', accentColor: '#FFAD33', emissive: true, descriptionZh: '赤金的脉搏沿着黑壳缓缓流淌。', descriptionEn: 'Molten gold pulsing slowly through dark basalt crust.', hintClueZh: '把脚下的厚重烘到能够流淌。', bonusWorldEffect: null },
    { id: 'steam', nameZh: '蒸汽', nameEn: 'Steam', tier: 1, category: 'nature', primaryColor: '#B4CADA', accentColor: '#FFFBF3', emissive: false, descriptionZh: '银白的轻纱从沸腾处飘起。', descriptionEn: 'Silver veil rising where cool water meets heat.', hintClueZh: '让一滴清凉遇见炽热的拥抱。', bonusWorldEffect: null },
    { id: 'rain', nameZh: '雨', nameEn: 'Rain', tier: 1, category: 'nature', primaryColor: '#2762CB', accentColor: '#7FE7FF', emissive: false, descriptionZh: '细密的蓝线把天和海缝在一起。', descriptionEn: 'Fine sapphire threads stitching sky and ocean together.', hintClueZh: '让高处的白絮变得沉甸甸。', bonusWorldEffect: null },
    { id: 'rock', nameZh: '岩石', nameEn: 'Rock', tier: 1, category: 'nature', primaryColor: '#51566E', accentColor: '#B6B5D5', emissive: false, descriptionZh: '棱角里留着大地冷却时的裂痕。', descriptionEn: 'Sharp facets bearing the fractures of cooling earth.', hintClueZh: '给滚烫的流光一个清凉的归宿。', bonusWorldEffect: null },
    { id: 'sand', nameZh: '沙', nameEn: 'Sand', tier: 1, category: 'nature', primaryColor: '#EAB648', accentColor: '#FFF2AA', emissive: false, descriptionZh: '金色微粒在晶面堆出小小沙丘。', descriptionEn: 'Golden grains piled into miniature dunes.', hintClueZh: '让潮汐慢慢磨平坚硬的棱角。', bonusWorldEffect: null },
    { id: 'cloud', nameZh: '云', nameEn: 'Cloud', tier: 1, category: 'nature', primaryColor: '#E3D8FF', accentColor: '#A8A3F3', emissive: false, descriptionZh: '柔白的峰峦漂浮在澄空里。', descriptionEn: 'Soft ivory peaks drifting across a clear zenith.', hintClueZh: '托起一缕温热的白雾，送往高处。', bonusWorldEffect: null },
    { id: 'dust', nameZh: '尘埃', nameEn: 'Dust', tier: 1, category: 'nature', primaryColor: '#A68A61', accentColor: '#ECD7BD', emissive: false, descriptionZh: '微光斜照，尘粒漫游如星。', descriptionEn: 'Sunlit motes wandering like tiny stars.', hintClueZh: '试着吹起地面最轻的碎屑。', bonusWorldEffect: null },
    { id: 'ice', nameZh: '冰', nameEn: 'Ice', tier: 1, category: 'nature', primaryColor: '#49C9E7', accentColor: '#E4FFFF', emissive: false, descriptionZh: '六角霜花凝住了蓝色的浪尖。', descriptionEn: 'Six-pointed frost freezing the crest of a blue wave.', hintClueZh: '让一阵凛冽掠过平静的波纹。', bonusWorldEffect: null },
    { id: 'lightning', nameZh: '雷电', nameEn: 'Lightning', tier: 1, category: 'nature', primaryColor: '#9755FF', accentColor: '#FFF49A', emissive: true, descriptionZh: '紫白裂光在天际分出枝杈。', descriptionEn: 'Violet-white forked lightning splitting the sky.', hintClueZh: '在高空的柔软深处点起炽光。', bonusWorldEffect: null },

    { id: 'island', nameZh: '岛屿', nameEn: 'Island', tier: 2, category: 'ecology', primaryColor: '#399579', accentColor: '#DCAE67', emissive: false, descriptionZh: '碧色的山脊从潮声里探出头。', descriptionEn: 'Jade ridges emerging above the rolling surf.', hintClueZh: '再给湿软的岸基添一层厚重。', bonusWorldEffect: null },
    { id: 'ocean', nameZh: '海洋', nameEn: 'Ocean', tier: 2, category: 'ecology', primaryColor: '#075ABC', accentColor: '#39EBEC', emissive: false, descriptionZh: '深蓝一层层涌向银白的岸。', descriptionEn: 'Deep indigo swells surging toward silver shores.', hintClueZh: '让两滴同源的澄澈汇在一起。', bonusWorldEffect: 'ocean_waves' },
    { id: 'volcano', nameZh: '火山', nameEn: 'Volcano', tier: 2, category: 'ecology', primaryColor: '#AC342A', accentColor: '#FF8534', emissive: false, descriptionZh: '暗红的山口吐出一串金色余烬。', descriptionEn: 'A crimson caldera breathing a trail of golden sparks.', hintClueZh: '让新升的陆地藏一颗炽热的心。', bonusWorldEffect: 'volcano_embers' },
    { id: 'seed', nameZh: '种子', nameEn: 'Seed', tier: 2, category: 'ecology', primaryColor: '#AF742E', accentColor: '#D8F76C', emissive: false, descriptionZh: '琥珀外壳里蜷着一抹嫩绿。', descriptionEn: 'A tender sprout curled inside an amber shell.', hintClueZh: '唤醒湿润地表下沉睡的愿望。', bonusWorldEffect: null },
    { id: 'plant', nameZh: '植物', nameEn: 'Plant', tier: 2, category: 'ecology', primaryColor: '#77C234', accentColor: '#DFFF80', emissive: false, descriptionZh: '一对新叶在晶簇间舒展。', descriptionEn: 'Fresh leaves unfurling between crystal facets.', hintClueZh: '让从天而降的甘霖叩响大地。', bonusWorldEffect: null },
    { id: 'forest', nameZh: '森林', nameEn: 'Forest', tier: 2, category: 'ecology', primaryColor: '#126343', accentColor: '#7EE592', emissive: false, descriptionZh: '层层树冠铺出浓绿的波浪。', descriptionEn: 'Layered canopies rolling like emerald waves.', hintClueZh: '让两抹新绿并肩，互相遮荫。', bonusWorldEffect: 'forest_grove' },
    { id: 'storm', nameZh: '风暴', nameEn: 'Storm', tier: 2, category: 'ecology', primaryColor: '#42438F', accentColor: '#A9A0FF', emissive: false, descriptionZh: '深靛旋臂裹着骤亮的天光。', descriptionEn: 'Indigo squalls wrapping flashes of sudden sky-fire.', hintClueZh: '让垂落的银丝在急流中倾斜。', bonusWorldEffect: null },
    { id: 'rainbow', nameZh: '彩虹', nameEn: 'Rainbow', tier: 2, category: 'ecology', primaryColor: '#F27299', accentColor: '#FFEB67', emissive: false, descriptionZh: '七色弧桥横跨洗净的天空。', descriptionEn: 'A seven-hued bridge spanning the washed horizon.', hintClueZh: '请一束暖光穿过漫天的细珠。', bonusWorldEffect: 'rainbow_arch' },
    { id: 'crystal', nameZh: '水晶', nameEn: 'Crystal', tier: 2, category: 'ecology', primaryColor: '#AE50D2', accentColor: '#FFC5FA', emissive: false, descriptionZh: '紫晶的每一道切面都折着光。', descriptionEn: 'Amethyst facets refracting every passing ray.', hintClueZh: '让坚实的棱角与寒意彼此映照。', bonusWorldEffect: 'crystal_cluster' },
    { id: 'glass', nameZh: '玻璃', nameEn: 'Glass', tier: 2, category: 'ecology', primaryColor: '#88E1D8', accentColor: '#F0FFFD', emissive: false, descriptionZh: '透明薄壳映着倒悬的世界。', descriptionEn: 'A translucent vessel mirroring an inverted world.', hintClueZh: '把岸边的细粒烧到通透。', bonusWorldEffect: null },

    { id: 'life', nameZh: '生命', nameEn: 'Life', tier: 3, category: 'life', primaryColor: '#12DFA1', accentColor: '#FFF5A0', emissive: true, descriptionZh: '翠金的光点跳出第一声心音。', descriptionEn: 'Emerald-gold motes beating with the very first pulse.', hintClueZh: '把清澈的脉动送进新生的叶脉。', bonusWorldEffect: null },
    { id: 'flower', nameZh: '花朵', nameEn: 'Flower', tier: 3, category: 'life', primaryColor: '#ED5499', accentColor: '#FFDAC1', emissive: false, descriptionZh: '粉色花瓣捧着一粒金光。', descriptionEn: 'Rose petals cradling a drop of warm sunlight.', hintClueZh: '让新绿向着温暖舒展身姿。', bonusWorldEffect: 'flower_meadow' },
    { id: 'fish', nameZh: '游鱼', nameEn: 'Fish', tier: 3, category: 'life', primaryColor: '#1394CF', accentColor: '#FFAD61', emissive: false, descriptionZh: '一尾流光在浅滩划出银线。', descriptionEn: 'A darting shimmer sketching silver wakes through shallows.', hintClueZh: '给初醒的心跳一片蔚蓝的家。', bonusWorldEffect: 'fish_school' },
    { id: 'creature', nameZh: '灵兽', nameEn: 'Spirit Beast', tier: 3, category: 'life', primaryColor: '#B274E2', accentColor: '#89FFF3', emissive: false, descriptionZh: '紫晶小兽踩着苔藓轻轻跃起。', descriptionEn: 'A violet spirit stag leaping softly across mossy hills.', hintClueZh: '让一颗跳动的心走进绿荫。', bonusWorldEffect: 'creature_companion' },
    { id: 'sun', nameZh: '太阳', nameEn: 'Sun', tier: 3, category: 'life', primaryColor: '#FF9925', accentColor: '#FFF6A4', emissive: true, descriptionZh: '金轮把晨曦洒在小岛的尖顶。', descriptionEn: 'A golden disc pouring dawn over the island spire.', hintClueZh: '给天边的一点微光再添一份热。', bonusWorldEffect: 'sun_halo' },
    { id: 'moon', nameZh: '月亮', nameEn: 'Moon', tier: 3, category: 'life', primaryColor: '#AAB9F7', accentColor: '#F4FAFF', emissive: false, descriptionZh: '银色弯钩牵着静夜的潮汐。', descriptionEn: 'A silver crescent tugging gently at midnight tides.', hintClueZh: '让夜空的光落在冷硬的灰壳上。', bonusWorldEffect: 'moon_reflection' },
    { id: 'time', nameZh: '时间', nameEn: 'Time', tier: 3, category: 'life', primaryColor: '#C29754', accentColor: '#FFEBC4', emissive: false, descriptionZh: '金砂穿过细颈，昼夜悄然换班。', descriptionEn: 'Golden sand slipping through glass as days turn quietly.', hintClueZh: '用透明的容器盛下流动的细粒。', bonusWorldEffect: null },
    { id: 'daynight', nameZh: '昼夜', nameEn: 'Day & Night', tier: 3, category: 'life', primaryColor: '#353F93', accentColor: '#F6A588', emissive: false, descriptionZh: '金蓝两半在地平线轮流醒来。', descriptionEn: 'Amber day and cobalt night trading watch along the rim.', hintClueZh: '让白昼与长夜的守望者相逢。', bonusWorldEffect: null },

    { id: 'human', nameZh: '旅者', nameEn: 'Traveler', tier: 4, category: 'cosmos', primaryColor: '#CC8959', accentColor: '#FFE7B4', emissive: false, descriptionZh: '小小的行囊里装着远方。', descriptionEn: 'A tiny satchel carrying dreams of distant horizons.', hintClueZh: '请初醒的心跳在大地上留下足迹。', bonusWorldEffect: null },
    { id: 'campfire', nameZh: '篝火', nameEn: 'Campfire', tier: 4, category: 'cosmos', primaryColor: '#EF4523', accentColor: '#FFD36B', emissive: true, descriptionZh: '橘红的火舌舔亮了围坐的影子。', descriptionEn: 'Tangerine flames warming gathered silhouettes at dusk.', hintClueZh: '为远行的脚步留一团温暖。', bonusWorldEffect: 'campfire_glow' },
    { id: 'village', nameZh: '村落', nameEn: 'Village', tier: 4, category: 'cosmos', primaryColor: '#B75D47', accentColor: '#FFD584', emissive: false, descriptionZh: '海风里升起第一缕炊烟。', descriptionEn: 'The first ribbon of hearth smoke curling into sea wind.', hintClueZh: '让远行的人在四面环海处安家。', bonusWorldEffect: null },
    { id: 'lighthouse', nameZh: '灯塔', nameEn: 'Lighthouse', tier: 4, category: 'cosmos', primaryColor: '#F3EBDD', accentColor: '#FF7058', emissive: true, descriptionZh: '白塔的光束扫过夜航的海面。', descriptionEn: 'A striped beacon sweeping across nocturnal waters.', hintClueZh: '把夜宿的暖光托上坚实的高处。', bonusWorldEffect: 'lighthouse_beam' },
    { id: 'city', nameZh: '城邦', nameEn: 'City', tier: 4, category: 'cosmos', primaryColor: '#527A93', accentColor: '#F8CE8B', emissive: false, descriptionZh: '层叠的屋脊点亮整片海湾。', descriptionEn: 'Tiered rooftops illuminating the entire bay.', hintClueZh: '把两处人家的炊烟连成街巷。', bonusWorldEffect: 'city_skyline' },
    { id: 'star', nameZh: '星辰', nameEn: 'Star', tier: 4, category: 'cosmos', primaryColor: '#FFD541', accentColor: '#FFFFDB', emissive: true, descriptionZh: '一粒金芒在无边夜色里眨眼。', descriptionEn: 'A golden spark winking across infinite obsidian night.', hintClueZh: '让两簇相同的炽热彼此辉映。', bonusWorldEffect: 'star_orbit' },
    { id: 'galaxy', nameZh: '星系', nameEn: 'Galaxy', tier: 4, category: 'cosmos', primaryColor: '#8850EA', accentColor: '#FF9DE8', emissive: true, descriptionZh: '紫色旋臂把万千光点揽入怀里。', descriptionEn: 'Amethyst spiral arms embracing a million drifting lights.', hintClueZh: '让两盏遥远的天灯相互环绕。', bonusWorldEffect: 'galaxy_orbit' },
    { id: 'cosmos', nameZh: '创世宇宙', nameEn: 'Cosmos', tier: 4, category: 'cosmos', primaryColor: '#26349E', accentColor: '#6CF6FF', emissive: true, descriptionZh: '星海向四壁铺开，万物在掌中回响。', descriptionEn: 'Starfields unfold across the room as creation echoes in your palm.', hintClueZh: '让天上的光河映照人间的灯窗。', bonusWorldEffect: null }
  ];

  // Exact 36 Primary Recipes (first 12 drive the official 30s Guided Demo!)
  const PRIMARY_RECIPES = [
    ['water', 'earth', 'mud'],
    ['mud', 'earth', 'island'],
    ['water', 'fire', 'steam'],
    ['steam', 'wind', 'cloud'],
    ['cloud', 'water', 'rain'],
    ['earth', 'rain', 'plant'],
    ['plant', 'water', 'life'],
    ['life', 'earth', 'human'],
    ['human', 'island', 'village'],
    ['fire', 'fire', 'star'],
    ['star', 'star', 'galaxy'],
    ['galaxy', 'village', 'cosmos'],
    ['fire', 'earth', 'lava'],
    ['lava', 'water', 'rock'],
    ['water', 'rock', 'sand'],
    ['earth', 'wind', 'dust'],
    ['water', 'wind', 'ice'],
    ['cloud', 'fire', 'lightning'],
    ['water', 'water', 'ocean'],
    ['island', 'lava', 'volcano'],
    ['mud', 'rain', 'seed'],
    ['plant', 'plant', 'forest'],
    ['rain', 'wind', 'storm'],
    ['rain', 'sun', 'rainbow'],
    ['rock', 'ice', 'crystal'],
    ['sand', 'fire', 'glass'],
    ['plant', 'sun', 'flower'],
    ['life', 'ocean', 'fish'],
    ['life', 'forest', 'creature'],
    ['star', 'fire', 'sun'],
    ['rock', 'star', 'moon'],
    ['glass', 'sand', 'time'],
    ['sun', 'moon', 'daynight'],
    ['human', 'fire', 'campfire'],
    ['rock', 'campfire', 'lighthouse'],
    ['village', 'village', 'city']
  ];

  // Exact 24 Alternate Recipes
  const ALTERNATE_RECIPES = [
    ['mud', 'lightning', 'life'],
    ['fire', 'ice', 'steam'],
    ['earth', 'steam', 'mud'],
    ['steam', 'steam', 'cloud'],
    ['cloud', 'cloud', 'rain'],
    ['earth', 'earth', 'rock'],
    ['rock', 'wind', 'sand'],
    ['sand', 'wind', 'dust'],
    ['water', 'ice', 'ocean'],
    ['rock', 'lava', 'volcano'],
    ['earth', 'cloud', 'seed'],
    ['seed', 'water', 'plant'],
    ['seed', 'rain', 'plant'],
    ['rain', 'lightning', 'storm'],
    ['cloud', 'sun', 'rainbow'],
    ['sand', 'lightning', 'glass'],
    ['plant', 'rain', 'flower'],
    ['life', 'water', 'fish'],
    ['life', 'plant', 'creature'],
    ['lightning', 'star', 'sun'],
    ['forest', 'fire', 'campfire'],
    ['island', 'campfire', 'lighthouse'],
    ['village', 'lighthouse', 'city'],
    ['galaxy', 'city', 'cosmos']
  ];

  const SLICE_COUNT = 12;

  function recipeKey(a, b) {
    return a < b ? a + '+' + b : b + '+' + a;
  }

  const ELEMENT_BY_ID = {};
  ELEMENTS.forEach(function (el) {
    el.vfx = VFX_MAP[el.id] || { tier: 'subtle', weather: null, labelZh: '轻量粒子', labelEn: 'Subtle Burst' };
    el.isMilestone = MILESTONES.indexOf(el.id) !== -1;
    el.scenery = el.bonusWorldEffect ? SCENERY_NAMES[el.bonusWorldEffect] : null;
    ELEMENT_BY_ID[el.id] = el;
  });

  const ALL_RECIPES = [];
  const RECIPE_BY_KEY = {};
  const RECIPES_BY_RESULT = {};
  const RECIPES_USING = {};

  function registerRecipes(list, isPrimary) {
    list.forEach(function (row) {
      const rec = { a: row[0], b: row[1], result: row[2], isPrimary: isPrimary, key: recipeKey(row[0], row[1]) };
      ALL_RECIPES.push(rec);
      RECIPE_BY_KEY[rec.key] = rec;
      if (!RECIPES_BY_RESULT[rec.result]) RECIPES_BY_RESULT[rec.result] = [];
      RECIPES_BY_RESULT[rec.result].push(rec);
      [rec.a, rec.b].forEach(function (ing) {
        if (!RECIPES_USING[ing]) RECIPES_USING[ing] = [];
        if (RECIPES_USING[ing].indexOf(rec) === -1) RECIPES_USING[ing].push(rec);
      });
    });
  }

  registerRecipes(PRIMARY_RECIPES, true);
  registerRecipes(ALTERNATE_RECIPES, false);

  function lookupRecipe(a, b) {
    return RECIPE_BY_KEY[recipeKey(a, b)] || null;
  }

  // Oracle Hint Engine (mirroring HintEngine.kt: find closest craftable undiscovered recipe toward next milestone, or any undiscovered element)
  function computeOracleHint(discoveredSet, worldStage) {
    const nextStage = WORLD_STAGES[worldStage + 1] || null;
    if (nextStage && nextStage.injectionId) {
      const targetId = nextStage.injectionId;
      if (discoveredSet.has(targetId)) {
        return {
          type: 'inject',
          targetId: targetId,
          stage: nextStage
        };
      }
      // Backward BFS/search to find craftable recipe leading to targetId
      const craftable = findCraftableToward(targetId, discoveredSet, new Set());
      if (craftable) {
        return {
          type: 'craft',
          recipe: craftable,
          goalStage: nextStage
        };
      }
    }
    // Otherwise find first primary recipe whose inputs are known and result is unknown
    for (let i = 0; i < ALL_RECIPES.length; i++) {
      const r = ALL_RECIPES[i];
      if (!discoveredSet.has(r.result) && discoveredSet.has(r.a) && discoveredSet.has(r.b)) {
        return { type: 'craft', recipe: r, goalStage: null };
      }
    }
    return { type: 'complete' };
  }

  function findCraftableToward(targetId, discoveredSet, visited) {
    if (visited.has(targetId) || discoveredSet.has(targetId)) return null;
    visited.add(targetId);
    const producers = RECIPES_BY_RESULT[targetId] || [];
    for (let i = 0; i < producers.length; i++) {
      const r = producers[i];
      if (discoveredSet.has(r.a) && discoveredSet.has(r.b)) return r;
    }
    for (let i = 0; i < producers.length; i++) {
      const r = producers[i];
      if (!discoveredSet.has(r.a)) {
        const sub = findCraftableToward(r.a, discoveredSet, visited);
        if (sub) return sub;
      }
      if (!discoveredSet.has(r.b)) {
        const sub = findCraftableToward(r.b, discoveredSet, visited);
        if (sub) return sub;
      }
    }
    return null;
  }

  const SCREENSHOTS = [
    {
      src: './submission/screenshot_01_workbench.png',
      titleZh: '初始工作台 · 三窗暗夜玻璃 SpatialUI',
      titleEn: 'Workbench · 3-Window Dark Glass SpatialUI',
      tagZh: '阶段 1/8',
      tagEn: 'Stage 1/8',
      captionZh: '左窗元素图鉴、中上演化图谱、右窗手记与神谕环绕 73.7 cm 桌面星盘台座，100% PICO SpatialUI 原生渲染。',
      captionEn: 'Left Codex, Top Evolution Graph, and Right Log/Oracle flank the 73.7 cm astrolabe pedestal in 100% native PICO SpatialUI.'
    },
    {
      src: './submission/screenshot_02_rainbow_island.png',
      titleZh: '彩虹横跨微缩岛屿 · Rainbow Island',
      titleEn: 'Rainbow Arch Across Micro-Island',
      tagZh: '天象 · 彩虹',
      tagEn: 'Weather · Rainbow',
      captionZh: '「云 + 太阳 → 彩虹」或「雨 + 太阳 → 彩虹」，高饱和 3D 七色彩虹桥锚定微景中心，越过海岛山峰。',
      captionEn: 'Cloud + Sun (or Rain + Sun) spawns a high-saturation 3D rainbow prism arching over the miniature snow-capped island.'
    },
    {
      src: './submission/screenshot_03_lightning_strike.png',
      titleZh: '天降 3D 雷电 · 18 段分叉闪电',
      titleEn: 'Skyward 3D Lightning Strike',
      tagZh: '天象 · 雷电',
      tagEn: 'Weather · Lightning',
      captionZh: '「云 + 火 → 雷电」瞬间触发 18 段主干 + 5 条分叉的 3D 闪电自客厅上方劈向台座，配程序合成雷声。',
      captionEn: 'Cloud + Fire unleashes an 18-segment forked 3D lightning bolt from room ceiling to pedestal with procedural thunder.'
    },
    {
      src: './submission/screenshot_04_village.png',
      titleZh: '灯火人间与海岸灯塔 · Village & Lighthouse',
      titleEn: 'Glowing Village & Harbor Lighthouse',
      tagZh: '阶段 7/8',
      tagEn: 'Stage 7/8',
      captionZh: '村屋炊烟亮灯、木桥跨溪、灵鹿漫步、岸边灯塔点亮，生态与文明在同一座微缩海岛上生息共存。',
      captionEn: 'Lit timber cottages, arched creek bridges, spirit deer, and a glowing coastal lighthouse bring civilization alive.'
    },
    {
      src: './submission/screenshot_05_cosmic_finale.png',
      titleZh: '创世星海终幕 · Cosmic Finale',
      titleEn: 'Cosmic Finale · Room-Scale Starfield',
      tagZh: '阶段 8/8',
      tagEn: 'Stage 8/8',
      captionZh: '投入「创世宇宙」后，星幕越过桌沿向整个房间四壁铺开，浮现终幕诗句——「世界最初一无所有，直到你伸出了手。」',
      captionEn: 'Injecting Cosmos unfolds starlight rings across the entire room with the closing refrain: “The world began with nothing—until you reached out.”'
    },
    {
      src: './submission/cover_landscape_1920x1080.png',
      titleZh: '主视觉 · 把一座微缩宇宙放在桌面上',
      titleEn: 'Key Art · Grow a Universe on Your Table',
      tagZh: '官方主视觉',
      tagEn: 'Key Visual',
      captionZh: 'PICO Space Program 2026 参赛开源作品《创世实验台 Genesis Lab》横版主视觉海报（1920×1080）。',
      captionEn: 'Official 1920×1080 landscape key visual for Genesis Lab, an open-source PICO Space Program 2026 entry.'
    }
  ];

  global.GENESIS_DATA = {
    BASE_IDS: BASE_IDS,
    CATEGORIES: CATEGORIES,
    WORLD_STAGES: WORLD_STAGES,
    MILESTONES: MILESTONES,
    SCENERY_NAMES: SCENERY_NAMES,
    ELEMENTS: ELEMENTS,
    ELEMENT_BY_ID: ELEMENT_BY_ID,
    PRIMARY_RECIPES: PRIMARY_RECIPES,
    ALTERNATE_RECIPES: ALTERNATE_RECIPES,
    ALL_RECIPES: ALL_RECIPES,
    RECIPES_BY_RESULT: RECIPES_BY_RESULT,
    RECIPES_USING: RECIPES_USING,
    SLICE_COUNT: SLICE_COUNT,
    SCREENSHOTS: SCREENSHOTS,
    lookupRecipe: lookupRecipe,
    computeOracleHint: computeOracleHint
  };
})(window);
