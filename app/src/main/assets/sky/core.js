"use strict";

const assets = {logo:"logo",mark:"brand",star:"star",sleep:"sleep",payWeChat:"wx",payAlipay:"ali",
 contactWeChat:"wxcontact",contactDouyin:"dy",contactRed:"red"};
let apps=[], model={}, current="", opened=null, origin=null, toastTimer, modalData={}, guideExit="system";

const self = document.querySelector("#device");
const app = document.querySelector("#app");
const overlay = document.querySelector("#overlay");
const toast = document.querySelector("#toast");
const glyphs = {
  search:'<circle cx="10.5" cy="10.5" r="7.4"/><path d="m16 16 5 5"/>',
  exchange:'<path d="M3 8H20l-5-5M21 16H4l5 5"/>',
  tablet:'<rect x="4" y="2" width="16" height="20" rx="3"/><path d="M10 18.5h4"/>',
  computer:'<rect x="3" y="4" width="18" height="13" rx="2"/><path d="M2 20h20M9 14h6"/>',
  settings:'<circle cx="12" cy="12" r="7.6"/><circle cx="12" cy="12" r="2.8"/><path d="M12 2v2M12 20v2M2 12h2M20 12h2m-3-7-1.5 1.5M5 19l1.5-1.5M5 5l1.5 1.5M19 19l-1.5-1.5"/>',
  kids:'<circle cx="12" cy="12" r="9"/><path d="M8.7 14q3.3 4 6.6 0M9 10.1v.2m6-.2v.2M11 3q-1.5 4 2 3"/>',
  timer:'<circle cx="12" cy="13" r="8"/><path d="M10 2h4M12 5V2M12 9v4l3 1m3-7 2-2"/>',
  minusCircle:'<circle cx="12" cy="12" r="9"/><path d="M9 12h6"/>',
  home: '<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
  lock: '<rect x="5" y="10" width="14" height="11" rx="2.5"/><path d="M8 10V7a4 4 0 1 1 8 0v3m-4 4v3"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  calendar: '<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7 3v4m10-4v4M3 10h18m-13 5h1m3 0h1m3 0h1"/>',
  grid: '<rect x="3" y="3" width="7" height="7" rx="2"/><rect x="14" y="3" width="7" height="7" rx="2"/><rect x="3" y="14" width="7" height="7" rx="2"/><rect x="14" y="14" width="7" height="7" rx="2"/>',
  tiles: '<rect x="3" y="4" width="18" height="16" rx="3"/><path d="M3 9h18m-12 0v11m4-7h4m-4 3h4"/>',
  person: '<circle cx="12" cy="7" r="3.5"/><path d="M5 20v-2a7 7 0 0 1 14 0v2Z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  minus: '<path d="M5 12h14"/>',
  book: '<path d="M12 6c-3-2-6-3-9-2v14c3-1 6 0 9 2 3-2 6-3 9-2V4c-3-1-6 0-9 2Zm0 0v14"/>',
  story: '<rect x="5" y="3" width="15" height="18" rx="2.5"/><path d="M5 17h15M12 8c-1.1-2.1-4-1.5-4 .8 0 1.7 2 3.2 4 4.7 2-1.5 4-3 4-4.7 0-2.3-2.9-2.9-4-.8Z"/>',
  game: '<path d="M7 7h10a4 4 0 0 1 4 3.5l1 5.5a3 3 0 0 1-5 2.3L15 16H9l-2 2.3A3 3 0 0 1 2 16l1-5.5A4 4 0 0 1 7 7Z"/><path d="M7.5 10v4m-2-2h4m6.5 0h.1m3 2h.1"/>',
  play: '<path d="m8 5 11 7-11 7z"/>',
  pause: '<path d="M8 5v14m8-14v14"/>',
  spark: '<path d="M12 2 14.4 9.6 22 12l-7.6 2.4L12 22l-2.4-7.6L2 12l7.6-2.4L12 2Zm6 0v4m-2-2h4"/>',
  star: '<path d="m12 3 2.6 5.5 6.1.9-4.4 4.2 1.1 6.1-5.4-2.9-5.4 2.9 1.1-6.1-4.4-4.2 6.1-.9Z"/>',
  speaker: '<path d="M3 9h4l5-4v14l-5-4H3zM16 8a6 6 0 0 1 0 8m3-10a9 9 0 0 1 0 12"/>',
  bell: '<path d="M18 8a6 6 0 1 0-12 0c0 6-3 6-3 9h18c0-3-3-3-3-9Zm-8 12a2 2 0 0 0 4 0"/>',
  heart: '<path d="M12 20s-8.5-5.6-8.5-11.1a4.8 4.8 0 0 1 8.5-2.8 4.8 4.8 0 0 1 8.5 2.8C20.5 14.4 12 20 12 20Z"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/>',
  shield: '<path d="M12 3c2 2 4.5 3 8 3v5c0 4.6-2.8 7.2-8 10-5.2-2.8-8-5.4-8-10V6c3.5 0 6-1 8-3Z"/><path d="m9 12 2 2 4-4"/>',
  close: '<path d="m6 6 12 12M18 6 6 18"/>',
  next: '<path d="m9 6 6 6-6 6"/>',
  back: '<path d="m12 5-7 7 7 7m-7-7h15"/>',
  arrow: '<path d="M4 12h15m-6-6 6 6-6 6"/>',
  external: '<path d="M13 5h6v6m0-6-9 9"/><path d="M10 5H7a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-3"/>',
  check: '<path d="m5 12 4 4 10-10"/>',
  rotate: '<path d="M19 8a8 8 0 1 0 1 7M20 3v6h-6"/>',
  folder: '<path d="M3 7a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/>',
  eye: '<path d="M2 12s4.4-6.5 10-6.5S22 12 22 12s-4.4 6.5-10 6.5S2 12 2 12Z"/><circle cx="12" cy="12" r="2.5"/>',
  layers: '<path d="m12 3 9 5-9 5-9-5 9-5Zm-9 9 9 5 9-5m-18 4 9 5 9-5"/>',
  activity: '<path d="M3 13h4l2-7 4 13 2-6h6"/>',
  key: '<circle cx="8.5" cy="10" r="4.5"/><path d="m12 13 7 7 2-2m-6-2 2-2"/>',
  cup: '<path d="M4 7h13v8a4 4 0 0 1-4 4H8a4 4 0 0 1-4-4Zm13 2h2a2 2 0 0 1 0 4h-2m-9-9v1m4-1v1"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11 1.5 1.5M5 19l1.5-1.5m11-11L19 5"/>',
  moon: '<path d="M20 15.5A8.5 8.5 0 0 1 8.5 4 8.8 8.8 0 1 0 20 15.5Z"/>',
  mail: '<rect x="3" y="5" width="18" height="14" rx="3"/><path d="m4 8 8 6 8-6"/>',
  copy: '<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M15 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h2"/>',
  download: '<path d="M12 3v12m-4-4 4 4 4-4m-12 6v3h16v-3"/>',
};

const pages = {
  checkHome:["默认桌面检查","home","sky"], checkMismatch:["已选择但没生效","info","peach"], checkMissing:["未提供候选桌面","minusCircle","peach"], checkPass:["Home 返回正常","check","mint"],
  permissionPlan:["授权清单","shield","mint"], advanced:["电脑辅助检查","computer","sky"], advancedResult:["检查结果","activity","mint"],
  parent: ["概览", "grid", "lilac"], system: ["桌面与恢复", "shield", "mint"],
  apps: ["应用与分组", "tiles", "sky"], time: ["使用时间", "clock", "lilac"],
  quizRules: ["答题加时", "spark", "peach"], voice: ["语音提醒", "speaker", "rose"],
  author: ["打赏与联系", "heart", "peach"], feedback: ["反馈与更新", "info", "sky"],
};
const parentNav = ["parent", "system", "apps", "time", "quizRules", "voice", "author", "feedback"];
const groupInfo = {
  learn: ["学习", "book", "lilac"], story: ["故事", "story", "peach"],
  play: ["玩一会儿", "game", "mint"], none: ["不允许", "lock", "rose"],
};
const permissions = [
  { route: "guide", title: "通知权限", icon: "bell", tone: "sky", detail: "到点时，在其他应用里也能收到通知。点通知可进入休息页。", action: "允许通知" },
  { route: "guideHome", title: "默认桌面", icon: "home", tone: "lilac", detail: "设为默认后，按系统 Home 键可回到 HaloKids。可选桌面由平板系统提供。", action: "设为默认桌面" },
  { route: "guideAccess", title: "无障碍自动返回", icon: "shield", tone: "mint", detail: "误入其他系统桌面时尝试回到 HaloKids。默认仅识别桌面。家长可另开防跳过，在本机判断应用切换，不读取屏幕内容。", action: "打开无障碍设置" },
  { route: "guideUsage", title: "使用情况访问权", icon: "activity", tone: "lilac", detail: "到点时核对前台应用。另开防跳过后，还会在本机复核最近任务切换，不保存使用记录。", action: "打开使用情况设置" },
  { route: "guideOverlay", title: "上层显示权限", icon: "layers", tone: "peach", detail: "让 HaloKids 在到点时尝试显示休息页。具体效果取决于系统和应用状态。", action: "打开上层显示设置" },
];
const voiceOptions = [
  ["打开应用", "播报本段可用时间", "play"],
  ["回到儿童首页", "播报本段与今日余额", "home"],
  ["即将到点", "最后一分钟提醒收尾", "clock"],
  ["时间到", "提醒休息并提示答题入口", "bell"],
  ["1–3 岁答题朗读", "读题，也读出点选的答案", "speaker"],
];
const esc = (value) => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"})[c]);
const glyph = (name, className = "") => `<svg aria-hidden="true" class="icon ${className}" viewBox="0 0 24 24">${glyphs[name] ?? glyphs.info}</svg>`;
const chip = (name, tone = "lilac", big = false) => `<span class="icon-chip ${tone}${big ? " big" : ""}">${glyph(name)}</span>`;
const digit = n => String(n).padStart(2, "0");

function attrs(obj) {
  return Object.entries(obj).filter(([, value]) => value != null && value !== false)
    .map(([key, value]) => ` ${key}${value === true ? "" : '="' + esc(value) + '"'}`).join("");
}

function btn(label, config = {}) {
  const { style = "", icon, page, sheet, action, value, disabled, ariaLabel } = config;
  return `<button type="button" class="btn ${style}"${attrs({
    "data-page": page, "data-open": sheet, "data-action": action, "data-value": value,
    "aria-label": ariaLabel, disabled,
  })}>${icon ? glyph(icon) : ""}<span>${esc(label)}</span></button>`;
}

function row(label, config = {}) {
  const { value, detail, icon, tone, action, page, sheet, parameter, checked, disabled } = config;
  const isButton = (page || sheet || action) && !disabled;
  const isToggle = checked !== undefined;
  return `<${isButton ? "button" : "div"} class="row"${isButton ? attrs({
    type: "button", "data-page": page, "data-open": sheet, "data-action": action, "data-value": parameter,
    role: isToggle ? "switch" : null, "aria-checked": isToggle ? String(checked) : null,
  }) : ""}>
    ${icon ? chip(icon, tone) : ""}
    <span class="row-main"><span class="row-title">${esc(label)}</span>${detail ? `<small>${esc(detail)}</small>` : ""}</span>
    ${value != null ? `<span class="row-value">${esc(value)}</span>` : ""}
    ${isToggle ? '<span class="switch" aria-hidden="true"></span>' : isButton ? glyph("next", "chevron") : ""}
  </${isButton ? "button" : "div"}>`;
}

function choice(label, {selected, icon, tone, detail, value, action = "choose"} = {}) {
  return `<button class="choice" type="button" role="radio" aria-checked="${Boolean(selected)}"
    data-action="${esc(action)}" data-value="${esc(value)}">
    ${icon ? chip(icon, tone) : ""}
    <span class="choice-label">${esc(label)}${detail ? `<small>${esc(detail)}</small>` : ""}</span>
    <span class="radio" aria-hidden="true"></span>
  </button>`;
}

function panel(title, body, { icon, tone, meta = "", extra = "" } = {}) {
  return `<section class="surface panel">
    ${title ? `<header class="panel-head"><span class="inline">${icon ? chip(icon, tone) : ""}<h2>${esc(title)}</h2></span>${meta}</header>` : ""}
    ${body}${extra}
  </section>`;
}
const stack = (items) => `<div class="rows">${items.join("")}</div>`;
const stateBadge = (text, type = "", mark = "") => `<span class="state-badge ${type}">${mark ? glyph(mark) : ""}${esc(text)}</span>`;
const meter = (progress, label) => `<div class="meter" role="progressbar" aria-label="${esc(label)}" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${progress}"><span style="width:${progress}%"></span></div>`;
const note = (text, type = "", icon = "info") => `<div class="note ${type}">${glyph(icon)}<span>${esc(text)}</span></div>`;
const art = (sleep, extra = "") => `<div class="orbit ${extra}" aria-hidden="true"><img class="star-art" alt="" src="${sleep ? assets.sleep : assets.star}"></div>`;
const iconTile = (index, tiny = false) => realIcon(index,tiny);

function topBar(actions = "") {
  if(model.preview)actions=btn("结束预览",{action:"exit-preview",icon:"close"});
  return `<div class="status" aria-hidden="true"></div>
    <header class="appbar"><div class="identity"><img alt="" src="${assets.mark}"><b>HaloKids</b></div>
    <div class="toolbar">${actions}</div></header>`;
}
const parentActions = () => btn("家长模式",{icon:"exchange",page:"pinAdult",style:"mode-entry"}) + btn("增加时间", { icon: "plus", page: "pinQuick" })
  + btn("家长设置", { style: "soft", icon: "lock", page: "pin" });
const lockedAction = () => model.isAdult ? btn("返回家长桌面",{style:"soft",icon:"person",page:"adult"}) : model.firstSetup
  ? btn("完成设置，交给孩子", {style:"primary",icon:"check",action:"finish-setup"})
  : btn("锁定并回到首页", { style: "soft", icon: "lock", action: "lock-now" });
const backButton = (page, label = "返回") => btn(label, { icon: "back", page });

function announce(message) {
  clearTimeout(toastTimer);
  toast.textContent = message;
  toast.classList.add("visible");
  toastTimer = setTimeout(() => toast.classList.remove("visible"), 2600);
}
