'use strict';

/**
 * 数据引擎（Web Worker）：
 * - 用少量基础实体 + 模板 + 语体组合确定性展开出百万级条目；
 * - 主线程只按视口请求切片，内存中只保留当前可见行；
 * - 检索走组件索引（实体/模板/语体），避免对百万行逐条拼字符串。
 */

const CATS = { item: '物品', block: '建筑', unit: '单位', liquid: '液体', mechanic: '机制' };

const E = (id, zh, cat, tags, desc) => ({ id, zh, cat, tags, desc });

const ENTITIES = [
  E('copper', '铜', 'item', ['原版', '资源'], '原版基础资源，用于早期建筑、传送带与电力节点。'),
  E('lead', '铅', 'item', ['原版', '资源'], '原版基础资源，用于炮塔、弹药与防御建筑。'),
  E('silicon', '硅', 'item', ['原版', '合成'], '由沙子与煤冶炼，是高级建筑与单位的关键材料。'),
  E('graphite', '石墨', 'item', ['原版', '合成'], '由煤压制而成，用于炮塔弹药与电力设备。'),
  E('titanium', '钛', 'item', ['原版', '资源'], '中期资源，用于高级工厂、装甲与防御建筑。'),
  E('thorium', '钍', 'item', ['原版', '资源'], '后期放射性资源，用于反应堆与高级弹药。'),
  E('plastanium', '塑钢', 'item', ['原版', '合成'], '由钛与石油合成，用于高级墙体与单位。'),
  E('phase-fabric', '相织布', 'item', ['原版', '合成'], '高级合成材料，用于护盾与顶级单位。'),
  E('surge-alloy', '巨浪合金', 'item', ['原版', '合成'], '多种资源合成的高阶合金，用于顶级武器。'),
  E('blast-compound', '爆炸混合物', 'item', ['原版', '合成'], '火药类合成物，用于爆炸弹药与爆破钻。'),
  E('pyratite', '硫磺', 'item', ['原版', '合成'], '燃烧类材料，用于燃烧弹、推进器与电力。'),
  E('spore-pod', '孢子荚', 'item', ['原版', '合成'], '由培养机产出的生物材料，用于单位与医疗。'),
  E('scrap', '废料', 'item', ['原版', '资源'], '地图上的废料，可熔炼为废钢或回收利用。'),
  E('sand', '沙子', 'item', ['原版', '资源'], '玻璃与硅的原料，由抽沙机从沙地获取。'),
  E('metaglass', '玻璃', 'item', ['原版', '合成'], '由沙子与铅冶炼，用于液体管道与建筑。'),
  E('beryllium', '铍', 'item', ['埃塞里尔', '资源'], '埃塞里尔星球的基础资源，用于电力与建筑。'),
  E('tungsten', '钨', 'item', ['埃塞里尔', '资源'], '埃塞里尔资源，用于穿甲弹药与重型建筑。'),
  E('carbide', '碳化物', 'item', ['埃塞里尔', '合成'], '高温合成材料，用于耐热建筑与武器。'),
  E('fissile-matter', '裂变物质', 'item', ['埃塞里尔', '合成'], '反应堆副产物，用于顶级电力与武器。'),
  E('dense-alloy', '致密合金', 'item', ['埃塞里尔', '合成'], '高密度合金，用于重型防御与运输。'),
  E('oxide', '氧化物', 'item', ['埃塞里尔', '合成'], '埃塞里尔的中间产物，用于合成与电力。'),
  E('frost-stone', '霜石', 'item', ['破晓', '资源'], '破晓模组矿物，用于寒冷系建筑与生产链。'),
  E('magnesium', '镁晶', 'item', ['破晓', '资源'], '破晓模组矿物，用于轻量化结构与电力设备。'),
  E('chromium', '铬', 'item', ['破晓', '资源'], '破晓模组矿物，用于高强度墙体与单位。'),
  E('steel-scrap', '废钢', 'item', ['破晓', '合成'], '破晓模组基础材料，由废铁炼制而成。'),
  E('iron-scrap', '废铁', 'item', ['破晓', '资源'], '破晓模组早期资源，可加工为废钢。'),

  E('conveyor', '传送带', 'block', ['原版', '物流'], '基础物流方块，单向低速运输物品。'),
  E('titanium-conveyor', '钛传送带', 'block', ['原版', '物流'], '高速传送带，适合长距离与高吞吐运输。'),
  E('armored-conveyor', '装甲传送带', 'block', ['原版', '物流'], '可承受爆炸伤害的加固传送带。'),
  E('junction', '交叉器', 'block', ['原版', '物流'], '让两条传送带交叉通过而不混合物品。'),
  E('router', '路由器', 'block', ['原版', '物流'], '把输入的物品均匀分配到多个方向。'),
  E('sorter', '分类器', 'block', ['原版', '物流'], '按物品类型分流到指定方向。'),
  E('unloader', '卸载器', 'block', ['原版', '物流'], '从核心或容器中取出指定物品。'),
  E('mechanical-drill', '机械钻', 'block', ['原版', '采矿'], '消耗电力的基础采矿设备，覆盖矿物格开采。'),
  E('pneumatic-drill', '气压钻', 'block', ['原版', '采矿'], '用液体冷却的高速钻头，效率高于机械钻。'),
  E('laser-drill', '激光钻', 'block', ['原版', '采矿'], '中后期大范围采矿设备，耗电较高。'),
  E('blast-drill', '爆破钻', 'block', ['原版', '采矿'], '用爆炸物开采硬质矿物，适合高硬度矿脉。'),
  E('water-extractor', '水泵', 'block', ['原版', '液体'], '从水面抽取液体，为冷却与生产供水。'),
  E('graphite-press', '石墨压机', 'block', ['原版', '生产'], '把煤压制成石墨的基础生产方块。'),
  E('silicon-smelter', '硅冶炼厂', 'block', ['原版', '生产'], '把沙子与煤冶炼成硅。'),
  E('plastanium-compressor', '塑钢压缩机', 'block', ['原版', '生产'], '把钛与石油合成塑钢。'),
  E('phase-weaver', '相织布编织机', 'block', ['原版', '生产'], '把钛与沙子合成相织布，耗电较高。'),
  E('surge-smelter', '巨浪冶炼厂', 'block', ['原版', '生产'], '把多种材料合成巨浪合金。'),
  E('cryofluid-mixer', '冷冻液混合器', 'block', ['原版', '液体'], '把水与钛合成冷冻液，用于冷却。'),
  E('combustion-generator', '内燃发电机', 'block', ['原版', '电力'], '燃烧可燃资源发电的基础设备。'),
  E('thermal-generator', '热能发电机', 'block', ['原版', '电力'], '利用地热源发电，需要放在热区。'),
  E('steam-generator', '蒸汽发电机', 'block', ['原版', '电力'], '用蒸汽与热量发电，需要持续供水。'),
  E('solar-panel', '太阳能板', 'block', ['原版', '电力'], '白天稳定发电，夜晚效率下降。'),
  E('battery', '电池', 'block', ['原版', '电力'], '储存电力，平衡发电与用电波动。'),
  E('power-node', '电力节点', 'block', ['原版', '电力'], '连接电力网络，有固定连接范围。'),
  E('duo', '双管炮', 'block', ['原版', '炮塔'], '早期基础炮塔，耗弹低、射程短。'),
  E('salvo', '齐射炮', 'block', ['原版', '炮塔'], '中期高射速炮塔，适合密集火力。'),
  E('cyclone', '气旋炮', 'block', ['原版', '炮塔'], '高伤害防空炮塔，对空中单位有效。'),
  E('spectre', '幽灵炮', 'block', ['原版', '炮塔'], '远程高精度炮塔，需要稳定弹药供应。'),
  E('meltdown', '熔毁炮', 'block', ['原版', '炮塔'], '穿甲激光炮塔，适合对付重甲目标。'),
  E('lancer', '长矛炮', 'block', ['原版', '炮塔'], '穿透型直线炮塔，适合狭窄通道。'),
  E('arc', '电弧炮', 'block', ['原版', '炮塔'], '链式闪电炮塔，可同时命中多个目标。'),
  E('copper-wall', '铜墙', 'block', ['原版', '防御'], '早期低成本防御墙，生命值较低。'),
  E('titanium-wall', '钛墙', 'block', ['原版', '防御'], '中期防御墙，抗打击能力明显提升。'),
  E('plastanium-wall', '塑钢墙', 'block', ['原版', '防御'], '高强度防御墙，适合核心防线。'),
  E('phase-wall', '相织布墙', 'block', ['原版', '防御'], '高级墙体，可反射部分伤害。'),
  E('core-shard', '核心', 'block', ['原版', '核心'], '基地中心，存储资源并提供建造范围。'),
  E('unit-factory', '单位工厂', 'block', ['原版', '单位'], '生产地面或空中单位，需要对应资源。'),
  E('repair-point', '维修点', 'block', ['原版', '辅助'], '修复范围内的建筑与单位。'),
  E('mass-driver', '质量驱动器', 'block', ['原版', '物流'], '远距离投送物品，需要两端配对。'),
  E('logic-processor', '逻辑处理器', 'block', ['原版', '逻辑'], '运行逻辑代码，读取并控制建筑状态。'),

  E('dagger', '匕首', 'unit', ['原版', '地面'], '基础地面单位，造价低、适合早期支援。'),
  E('mace', '狼牙棒', 'unit', ['原版', '地面'], '中期重装地面单位，血量与伤害更高。'),
  E('fortress', '堡垒', 'unit', ['原版', '地面'], '高生命值防御型地面单位。'),
  E('scepter', '权杖', 'unit', ['原版', '地面'], '高级地面单位，火力与生存兼备。'),
  E('reign', '统治', 'unit', ['原版', '地面'], '顶级地面单位，造价高但压制力强。'),
  E('nova', '新星', 'unit', ['原版', '支援'], '基础支援单位，可治疗友军与建筑。'),
  E('pulsar', '脉冲星', 'unit', ['原版', '支援'], '范围治疗支援单位，适合跟随主力。'),
  E('quasar', '类星体', 'unit', ['原版', '支援'], '高级支援单位，治疗效率更高。'),
  E('vela', '船帆座', 'unit', ['原版', '支援'], '支援型飞行单位，可远程修复。'),
  E('corvus', '乌鸦座', 'unit', ['原版', '支援'], '顶级支援飞行单位，治疗能力最强。'),
  E('crawler', '爬虫', 'unit', ['原版', '地面'], '自杀式爆炸单位，用于冲击防线。'),
  E('atrax', '蛛形', 'unit', ['原版', '地面'], '快速地面单位，适合骚扰与包抄。'),
  E('spiroct', '旋涡', 'unit', ['原版', '地面'], '中期爬行单位，兼顾速度与输出。'),
  E('arkyid', '蛛王', 'unit', ['原版', '地面'], '重型爬行单位，血量厚、推进慢。'),
  E('toxopid', '毒素蛛', 'unit', ['原版', '地面'], '带毒攻击的爬行单位，持续伤害高。'),
  E('flare', '耀斑', 'unit', ['原版', '空中'], '基础空中单位，速度快但脆。'),
  E('horizon', '地平线', 'unit', ['原版', '空中'], '高速空中单位，适合突袭后排。'),
  E('zenith', '天顶', 'unit', ['原版', '空中'], '中型轰炸单位，对建筑威胁大。'),
  E('antumbra', '半影', 'unit', ['原版', '空中'], '高级轰炸单位，载弹量与伤害更高。'),
  E('eclipse', '日蚀', 'unit', ['原版', '空中'], '顶级轰炸单位，后期攻坚主力。'),
  E('mono', '单色', 'unit', ['原版', '空中'], '基础飞行单位，造价低、机动性好。'),
  E('poly', '多色', 'unit', ['原版', '空中'], '维修型飞行单位，可修复建筑。'),
  E('mega', '巨型', 'unit', ['原版', '空中'], '大型运输飞行单位，可搬运方块。'),
  E('quad', '四轴', 'unit', ['原版', '空中'], '重型轰炸飞行单位，载弹量可观。'),
  E('navanax', '海蝎', 'unit', ['原版', '海军'], '海军单位，适合水域作战与登陆支援。'),
  E('bomber', '轰炸机', 'unit', ['原版', '空中'], '空中轰炸单位，对固定目标效率高。'),

  E('water', '水', 'liquid', ['原版', '液体'], '最基础的液体，用于冷却、发电与生产。'),
  E('slag', '熔渣', 'liquid', ['原版', '液体'], '熔炼副产物，可用于发电与部分生产链。'),
  E('oil', '石油', 'liquid', ['原版', '液体'], '由抽油机获取，用于塑钢与燃料生产。'),
  E('cryofluid', '冷冻液', 'liquid', ['原版', '液体'], '由水与钛合成，用于反应堆与炮塔冷却。'),

  E('core', '核心', 'mechanic', ['机制', '基地'], '基地中心，存储资源、提供建造范围，被摧毁即失败。'),
  E('wave', '波次', 'mechanic', ['机制', '敌人'], '生存模式按波次刷新敌人，间隔与强度随进度变化。'),
  E('power', '电力', 'mechanic', ['机制', '能源'], '发电机产出、电池储存、节点传输，超出范围需要中继。'),
  E('logistics', '物流', 'mechanic', ['机制', '运输'], '用传送带、管道与质量驱动器把物品送到需要的位置。'),
  E('liquid-system', '液体系统', 'mechanic', ['机制', '液体'], '水泵抽取、导管运输，缺液会让部分建筑停摆。'),
  E('tech-tree', '科技树', 'mechanic', ['机制', '解锁'], '按前置节点逐级解锁内容，研究需要消耗资源。'),
  E('unit-cap', '单位上限', 'mechanic', ['机制', '单位'], '由核心等级与地图规则决定，达到上限无法继续生产。'),
  E('schematics', '蓝图', 'mechanic', ['机制', '建造'], '保存建筑布局，可跨存档复用，快速搭建标准化产线。'),
  E('logic', '逻辑', 'mechanic', ['机制', '自动化'], '处理器、内存元胞与开关组成逻辑系统，可编程控制。'),
  E('sector', '区块', 'mechanic', ['机制', '战役'], '战役由多个区块组成，占领后可获得资源与科技进展。'),
  E('launch', '发射', 'mechanic', ['机制', '战役'], '把核心发射到新区域重新开局，携带部分资源。'),
  E('ammo', '炮塔弹药', 'mechanic', ['机制', '战斗'], '炮塔需要持续弹药供应，断弹会直接失去火力。'),
  E('repair', '维修', 'mechanic', ['机制', '防御'], '维修点与支援单位可恢复建筑和单位的生命值。'),
  E('shield', '护盾', 'mechanic', ['机制', '防御'], '护盾吸收伤害并消耗电力，需要稳定供电维持。'),
  E('terrain', '地形', 'mechanic', ['机制', '地图'], '地形影响通行、采矿与防御布置，窄口更利于防守。'),
  E('resources', '资源', 'mechanic', ['机制', '经济'], '资源分基础矿产、合成材料与特殊材料，决定科技节奏。'),
  E('campaign', '战役', 'mechanic', ['机制', '模式'], '以区块推进为核心的模式，兼顾生产、防守与探索。'),
  E('difficulty', '难度', 'mechanic', ['机制', '设置'], '难度影响敌人强度、资源倍率与波次压力。')
];

const TEMPLATES = {
  item: [
    '%e怎么造', '%e有什么用', '%e的属性', '%e从哪获得', '%e适合什么阶段',
    '%e和哪些东西搭配', '%e消耗多少', '%e由什么生产', '%e需要什么设备', '%e能造什么',
    '%e值不值得造', '%e怎么运输', '%e能堆叠吗', '%e难不难获得', '%e前期有用吗', '%e后期还重要吗'
  ],
  block: [
    '%e怎么建造', '%e需要什么材料', '%e有什么用', '%e的耗电是多少', '%e能生产什么',
    '%e适合放在哪里', '%e和什么搭配', '%e的防御强度如何', '%e需要弹药吗', '%e怎么供电',
    '%e选哪个好', '%e前期要造吗', '%e有什么缺点', '%e怎么升级', '%e占地多大', '%e稳定吗'
  ],
  unit: [
    '%e怎么生产', '%e需要什么材料', '%e有什么用', '%e的属性', '%e怎么打',
    '%e怕什么武器', '%e适合进攻还是防守', '%e的射程多少', '%e快不快', '%e值得造吗',
    '%e和谁搭配', '%e怎么治疗', '%e能对空吗', '%e造价高吗', '%e有什么弱点', '%e怎么克制'
  ],
  liquid: [
    '%e怎么获得', '%e有什么用', '%e怎么运输', '%e需要什么设备', '%e有哪些用途', '%e危险吗',
    '%e怎么储存', '%e和什么反应', '%e怎么生产', '%e能发电吗', '%e会冷却什么', '%e有哪些来源'
  ],
  mechanic: [
    '%e是什么', '%e怎么玩', '%e有什么技巧', '%e怎么提高', '%e的机制是什么', '%e怎么计算',
    '%e有什么限制', '%e新手要注意什么', '%e和老版本有区别吗', '%e怎么优化', '%e有什么用',
    '%e最佳做法是什么', '%e常见误区', '%e怎么快速上手', '%e影响大吗', '%e和什么相关'
  ]
};

const PREFIXES = [
  '', '请问', '想问一下', '帮我看下', '麻烦告诉我', '那个', '嗯', '话说', '再问下', '顺便问下',
  '我问问', '打扰一下', '请教一下', '帮忙查下', '能告诉我', '大佬', '老哥', '兄弟', '问个问题', '我想知道',
  '简单问下', '冒昧问下', '确认下', '再确认下', '请问一下', '想问个问题', '我想了解下', '能不能说下', '帮忙看看', '麻烦问下'
];

const SUFFIXES = [
  '', '呢', '啊', '谢谢', '可以吗', '拜托了', '麻烦了', '简单说下', '详细点', '举个例子',
  '有吗', '在哪', '怎么用', '需要注意什么', '有区别吗', '值得吗', '有必要吗', '难吗', '贵吗', '推荐吗'
];

let entities = ENTITIES.slice();
let templates = TEMPLATES;
let source = 'builtin';

let buckets = [];
let total = 0;
let styleCount = PREFIXES.length * SUFFIXES.length;
let styleHay = [];
let ids = null;
let idsTotal = 0;

function buildStyleHay() {
  styleHay = new Array(styleCount);
  let k = 0;
  for (let pi = 0; pi < PREFIXES.length; pi++) {
    for (let si = 0; si < SUFFIXES.length; si++) {
      styleHay[k++] = (PREFIXES[pi] + SUFFIXES[si]).toLowerCase();
    }
  }
}

function rebuild() {
  buildStyleHay();
  buckets = [];
  let offset = 0;
  for (const cat of Object.keys(templates)) {
    const list = entities.filter((e) => e.cat === cat);
    const tpls = templates[cat];
    if (!list.length || !tpls || !tpls.length) continue;
    const count = list.length * tpls.length * styleCount;
    buckets.push({
      cat,
      ents: list,
      tpls,
      entHay: list.map((e) => (e.zh + ' ' + e.id + ' ' + e.tags.join(' ') + ' ' + e.desc).toLowerCase()),
      tplHay: tpls.map((t) => t.toLowerCase()),
      offset,
      count
    });
    offset += count;
  }
  total = offset;
  ids = null;
  idsTotal = total;
}

function mergeRemote(remote) {
  if (!remote || !Array.isArray(remote.entities)) return;
  const map = new Map(entities.map((e) => [e.id, e]));
  for (const e of remote.entities) {
    if (!e || !e.id || !e.zh || !templates[e.cat]) continue;
    map.set(e.id, {
      id: String(e.id),
      zh: String(e.zh),
      cat: e.cat,
      tags: Array.isArray(e.tags) ? e.tags.map(String) : ['远程'],
      desc: e.desc ? String(e.desc) : '',
      src: 'remote'
    });
  }
  entities = Array.from(map.values());
  if (remote.templates && typeof remote.templates === 'object') {
    const merged = {};
    for (const cat of Object.keys(templates)) {
      const extra = Array.isArray(remote.templates[cat]) ? remote.templates[cat].filter((x) => typeof x === 'string') : [];
      merged[cat] = templates[cat].concat(extra);
    }
    templates = merged;
  }
  source = 'remote';
}

function rowAt(index) {
  if (index < 0 || index >= total) return null;
  for (const b of buckets) {
    if (index < b.offset || index >= b.offset + b.count) continue;
    let local = index - b.offset;
    const s = local % styleCount;
    const rest = (local - s) / styleCount;
    const ti = rest % b.tpls.length;
    const ei = (rest - ti) / b.tpls.length;
    const e = b.ents[ei];
    const pi = Math.floor(s / SUFFIXES.length);
    const si = s % SUFFIXES.length;
    const text = PREFIXES[pi] + b.tpls[ti].replace('%e', e.zh) + SUFFIXES[si];
    return {
      i: index,
      cat: b.cat,
      catName: CATS[b.cat],
      zh: e.zh,
      text,
      desc: e.desc,
      tags: e.tags,
      src: e.src || 'builtin'
    };
  }
  return null;
}

function emptyResult(started) {
  ids = new Uint32Array(0);
  idsTotal = 0;
  return { total: 0, elapsed: performance.now() - started };
}

function search(q, cat) {
  const started = performance.now();
  const tokens = String(q || '').trim().toLowerCase().split(/\s+/).filter(Boolean);
  const scope = buckets.filter((b) => !cat || b.cat === cat);
  const scopeTotal = scope.reduce((sum, b) => sum + b.count, 0);

  if (!tokens.length) {
    if (!cat) {
      ids = null;
      idsTotal = total;
    } else {
      ids = new Uint32Array(scopeTotal);
      let k = 0;
      for (const b of scope) {
        for (let i = 0; i < b.count; i++) ids[k++] = b.offset + i;
      }
      idsTotal = scopeTotal;
    }
    return { total: scopeTotal, elapsed: performance.now() - started };
  }

  const allow = new Map();
  for (const b of scope) allow.set(b, { e: null, t: null, s: null, dead: false });

  for (const token of tokens) {
    const entHits = [];
    const tplHits = [];
    let ec = 0;
    let tc = 0;
    for (const b of scope) {
      const eh = [];
      for (let i = 0; i < b.entHay.length; i++) {
        if (b.entHay[i].indexOf(token) >= 0) eh.push(i);
      }
      entHits.push(eh);
      ec += eh.length;
      const th = [];
      for (let i = 0; i < b.tplHay.length; i++) {
        if (b.tplHay[i].indexOf(token) >= 0) th.push(i);
      }
      tplHits.push(th);
      tc += th.length;
    }
    const sh = [];
    for (let i = 0; i < styleCount; i++) {
      if (styleHay[i].indexOf(token) >= 0) sh.push(i);
    }

    let dim = ec > 0 ? 'e' : null;
    let best = ec > 0 ? ec : Infinity;
    if (tc > 0 && tc < best) { dim = 't'; best = tc; }
    if (sh.length > 0 && sh.length < best) { dim = 's'; best = sh.length; }
    if (!dim) return emptyResult(started);

    if (dim === 'e') {
      for (let bi = 0; bi < scope.length; bi++) {
        const a = allow.get(scope[bi]);
        if (a.dead) continue;
        const hit = new Set(entHits[bi]);
        if (!a.e) a.e = hit;
        else a.e = new Set([...a.e].filter((x) => hit.has(x)));
        // 该分类没有匹配实体时只淘汰这个分类，不影响其他分类
        if (!a.e.size) a.dead = true;
      }
    } else if (dim === 't') {
      for (let bi = 0; bi < scope.length; bi++) {
        const a = allow.get(scope[bi]);
        if (a.dead) continue;
        const hit = new Set(tplHits[bi]);
        if (!a.t) a.t = hit;
        else a.t = new Set([...a.t].filter((x) => hit.has(x)));
        if (!a.t.size) a.dead = true;
      }
    } else {
      const shSet = new Set(sh);
      for (const b of scope) {
        const a = allow.get(b);
        if (a.dead) continue;
        if (!a.s) a.s = shSet;
        else a.s = new Set([...a.s].filter((x) => shSet.has(x)));
        if (!a.s.size) a.dead = true;
      }
    }
  }

  const alive = scope.filter((b) => !allow.get(b).dead);
  if (!alive.length) return emptyResult(started);

  const plan = [];
  let cap = 0;
  for (const b of alive) {
    const a = allow.get(b);
    const e = a.e ? [...a.e] : null;
    const t = a.t ? [...a.t] : null;
    const s = a.s ? [...a.s] : null;
    plan.push({ b, e, t, s });
    cap += (e ? e.length : b.ents.length)
      * (t ? t.length : b.tpls.length)
      * (s ? s.length : styleCount);
  }

  const out = new Uint32Array(cap);
  let k = 0;
  for (const item of plan) {
    const b = item.b;
    const eList = item.e || range(b.ents.length);
    const tList = item.t || range(b.tpls.length);
    const sList = item.s || range(styleCount);
    for (const ei of eList) {
      for (const ti of tList) {
        const base = b.offset + (ei * b.tpls.length + ti) * styleCount;
        for (const si of sList) out[k++] = base + si;
      }
    }
  }
  ids = out;
  idsTotal = k;
  return { total: k, elapsed: performance.now() - started };
}

function range(n) {
  const out = new Array(n);
  for (let i = 0; i < n; i++) out[i] = i;
  return out;
}

function slice(start, count) {
  const from = Math.max(0, start | 0);
  const to = Math.min(idsTotal, from + (count | 0));
  const rows = [];
  for (let k = from; k < to; k++) {
    const row = rowAt(ids ? ids[k] : k);
    if (row) rows.push(row);
  }
  return rows;
}

function catCounts() {
  const map = {};
  for (const b of buckets) map[b.cat] = (map[b.cat] || 0) + b.count;
  return map;
}

self.onmessage = (event) => {
  const msg = event.data || {};
  try {
    switch (msg.type) {
      case 'init': {
        if (msg.remote) mergeRemote(msg.remote);
        rebuild();
        self.postMessage({
          type: 'ready',
          total,
          source,
          cats: Object.keys(CATS).map((key) => ({ key, name: CATS[key], count: catCounts()[key] || 0 }))
        });
        break;
      }
      case 'search': {
        const result = search(msg.q, msg.cat);
        self.postMessage({ type: 'searchResult', reqId: msg.reqId, total: result.total, elapsed: result.elapsed, source });
        break;
      }
      case 'slice': {
        const rows = slice(msg.start, msg.count);
        self.postMessage({ type: 'rows', reqId: msg.reqId, start: msg.start | 0, rows });
        break;
      }
      case 'detail': {
        const view = msg.view | 0;
        const globalIndex = ids ? (view >= 0 && view < ids.length ? ids[view] : -1) : view;
        const row = globalIndex >= 0 ? rowAt(globalIndex) : null;
        self.postMessage({ type: 'detail', reqId: msg.reqId, row });
        break;
      }
      default:
        break;
    }
  } catch (err) {
    self.postMessage({ type: 'error', message: String(err && err.message ? err.message : err) });
  }
};
