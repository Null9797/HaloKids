const healthRoutes=["checkHome","checkMismatch","checkMissing","checkPass","permissionPlan","advanced","advancedResult"];
function isGuardian(page){return parentNav.includes(page)||healthRoutes.includes(page);}
function roomGrid(indices,child=true){
  return `<div class="tile-grid">${indices.map(index=>`<button class="app-tile" type="button" aria-label="打开${esc(apps[index][0])}" data-action="${child?"launch-app":"open-adult-app"}" data-value="${index}">${iconTile(index)}<strong title="${esc(apps[index][0])}">${esc(apps[index][0])}</strong></button>`).join("")}</div>`;
}
function arc(value=1){
  const v=Math.max(0,Math.min(1,value));
  const a=(135+v*270)*Math.PI/180;
  return illustration("0 0 320 320",`<defs>${grad("bluearc","#42caf2","#4267ec")}</defs>
  <g transform="rotate(135 160 160)" fill="none" stroke-width="14" stroke-linecap="round">
  <circle cx="160" cy="160" r="144" pathLength="360" stroke-dasharray="270 360" stroke="#f9ffff"/>
  <circle cx="160" cy="160" r="144" class="arc-remaining" pathLength="360" stroke-dasharray="${270*v} 360" stroke="url(#bluearc)"/></g>
  <g fill="#4b81cd" opacity=".6">${Array.from({length:31},(_,i)=>`<rect x="158.7" y="30" rx="1.5" width="2.6" height="${i%5===0?9:4}" transform="rotate(${i*9-135} 160 160)"/>`).join("")}</g>
  <circle class="arc-end" fill="#fff" cx="${160+144*Math.cos(a)}" cy="${160+144*Math.sin(a)}" r="5"/>`,"time-arc")
}
function bigDuration(minutes,secs=0) {
  let h=Math.floor(minutes/60);
  return (h?h+":" : "") + digit(minutes%60)+":"+digit(secs);
}
function shelfItems(){
 return apps.map((_,i)=>i).filter(i=>model.assignments[i]===model.group);
}
function shelfCount(count){
 return count+" 个应用"+(count>12?glyph("arrow"):"");
}
function shelfContent(list){
 if(list.length)return roomGrid(list);
 const next=Object.keys(groupInfo).find(id=>id!=="none" && id!==model.group && model.assignments.includes(id));
 if(!next)return emptyLibrary();
 const [label,icon]=groupInfo[next];
 return `<div class="empty-state">${gem("folder","lilac")}<h2>${groupInfo[model.group][0]}组暂时是空的</h2>
          <p>可以先去其他分组看看。</p>${btn("去"+label,{style:"soft",icon,action:"group",value:next})}</div>`;
}
// The child sees sub-minute usage immediately, including a quick return via Home.
function dailyBalance(){
 const seconds=Math.max(0,model.dailySeconds ?? model.remaining*60);
 const m=Math.floor(seconds/60),s=seconds%60;
 if(!s)return m+"<small>分钟</small>";
 if(!m)return s+"<small>秒</small>";
 return m+"<small>分</small>"+digit(s)+"<small>秒</small>";
}
function childHome(page){
 const list=shelfItems();
 const paused=page==="paused", reward=model.quizWon;

 const duration=bigDuration(Math.floor(model.seconds/60),model.seconds%60);
 const percent=Math.round(100*model.dayFraction);
 const hint=paused?"已暂停 · 打开应用继续":reward?"挑战奖励 · 打开应用开始计时":"打开应用后开始计时";
 return topBar(parentActions())+`<main class="home-content">
    <section class="surface clock-card" aria-label="时间提醒">
      ${landscape()}
      <div class="clock-greeting"><h1>${esc(model.greeting)}${shapedSun()}</h1><p>${esc(model.date)}</p></div>
      <div class="clock-dial">
         ${arc(model.fraction)}
         <div class="clock-text"><div class="clock-kind">${glyph(paused?"pause":"timer")}本段可用</div>
           <h2 class="${duration.length>6?"long":""}" aria-label="本段可用 ${duration}">${duration}</h2>
         </div>
         ${art(false,"star-glide")}
         ${illustration("0 0 320 320",twinkle(57,208,10,"#ffd054")+twinkle(233,234,8,"#ffd054")+twinkle(247,211,4,"#fff")+twinkle(68,234,4,"#fff"),"spark-dial")}
      </div>
      <div class="time-balance">
        <div class="time-line"><span class="daily-label">${glyph("calendar")}今日剩余</span><strong class="daily-value">${dailyBalance()}</strong></div>
        ${meter(percent,"今日剩余时间")}
        <p>${esc(hint)}</p>
      </div>
    </section>
    <section class="shelf surface" aria-label="应用小屋">
      <header class="shelf-head"><h2>${littleHouse()}应用小屋</h2><small>${shelfCount(list.length)}</small></header>
      <div class="segments" role="group" aria-label="应用分组" data-group="${model.group}">
        ${Object.entries(groupInfo).slice(0,3).map(([id,[label,mark]])=>`<button class="segment" type="button" data-action="group" data-value="${id}" aria-pressed="${id===model.group}">${glyph(mark)}${label}</button>`).join("")}
      </div>
      <div class="shelf-scroll scroll" tabindex="0" aria-label="应用列表">
        ${shelfContent(list)}
      </div>
    </section>
  </main>`;
}
function modeConfirm(){
 return topBar(btn("取消",{action:"lock-now",icon:"close"}))+`<main class="center-screen"><section class="surface mode-switch">
  <div class="mode-badge">${gem("person","sky")}<h1>切换到家长模式？</h1><p>仅在这台平板上生效</p></div>
  ${stack([row("显示所有可启动的应用",{icon:"grid",tone:"sky",detail:"孩子的应用小屋和分组保持原样。"}),row("暂停儿童限制",{icon:"pause",tone:"peach",detail:"不扣用时，不弹休息页，不播报提醒，不自动拉回。"}),row("交给孩子前，点「切回儿童模式」",{icon:"kids",tone:"mint",detail:"立即恢复原规则和剩余时间。锁屏或重启后也会切回。"})])}
  <div class="actions">${btn("暂不切换",{action:"lock-now"})+btn("进入家长模式",{icon:"exchange",page:"adult",style:"primary"})}</div>
 </section></main>`;
}
function adultApps(){
 if(!apps.length)return emptyLibrary();
 return roomGrid(apps.map((_,i)=>i),false)+`<div class="empty-state no-results">${gem("search")}<h2>没有找到这个应用</h2><p>换个关键词，或查看全部应用。</p>${btn("显示全部",{page:"adult",style:"soft"})}</div>`;
}
function adultHome(){
 return topBar(btn("家长设置",{page:"parent",icon:"settings"})+btn("切回儿童模式",{icon:"kids",style:"primary",action:"lock-now"}))+
  `<main class="adult-work"><section class="adult-intro"><div><h1>家长模式</h1><p>儿童限制已暂停，孩子的时间不会减少。</p></div>
  ${btn("切换说明",{sheet:"adultInfo",icon:"info"})}</section>
  <section class="surface adult-dock"><header class="panel-head"><h2>全部应用 <small>${apps.length}</small></h2>
  <label class="search-control">${glyph("search")}<input id="adult-query" type="search" placeholder="搜索应用" aria-label="搜索应用" value="${esc(model.search)}" autocomplete="off"/></label></header>
  <div class="scroll all-apps" tabindex="0" aria-label="家长应用列表">${adultApps()}</div></section></main>`;
}
// Cache only static settings panels during a single verified visit. Content is
// keyed by the exact rendered markup. No forms, application list, or dialogs.
const panelCache=new Map();
function swapPanel(main,html,nav){
 const old=main.querySelector(".guardian-body");
 if(!["time","parent","quizRules","system"].includes(nav)){
    old.outerHTML=html;return;
 }
 const entry=panelCache.get(nav);
 if(entry?.html===html){
    if(entry.node!==old)old.replaceWith(entry.node);
    entry.node.scrollTop=0;
    return;
 }
 old.outerHTML=html;
 panelCache.set(nav,{html,node:main.querySelector(".guardian-body")});
}
function guardianPage(page,update=false){
 const detail=healthRoutes.includes(page);
 const nav=healthRoutes.includes(page)?"system":page;
 const view={parent:overview,system:systemSettings,apps:appsSettings,time:timeSettings,quizRules:quizSettings,voice:voiceSettings,author:authorSettings,feedback:updateSettings}[nav];
 const content=detail?healthPage(page):view(page);
 const auth=model.isAdult?"家长模式":model.firstSetup?"首次设置":"已验证 · 3 分钟";
 const modeLink=page==="parent"?btn("儿童分组一览",{icon:"eye",sheet:"childPreview",style:"soft"}):model.isAdult?btn("切回儿童模式",{icon:"kids",action:"lock-now",style:"primary"}):btn("切换家长模式",{icon:"exchange",page:"adultConfirm",style:"soft"});
 const heading=`<div class="page-name">${detail?btn("",{icon:"back",page:page==="advancedResult"?"advanced":"system",ariaLabel:"返回上级页面",style:"back-disc"}):""}
          <div><h1>${pages[detail?page:nav][0]}</h1>${detail?"":`<p>${guardianDescriptions[nav]}</p>`}</div>
       </div>`;
 const body=`<div class="guardian-body ${nav==="apps"?"apps-body":"scroll"}" data-screen="${detail?"health":nav}" ${nav!=="apps"?'tabindex="0"':""}>
       ${content}
     </div>`;
 if(update){
   // Keep the rail, its scroll and focus, and the lock button alive across pages.
   const rail=app.querySelector(".guardian-rail");
   const old=rail.querySelector("[aria-current]");
   const target=rail.querySelector(`.nav-button[data-page="${nav}"]`);
   if(old!==target){
     old?.removeAttribute("aria-current");
     target.setAttribute("aria-current","page");
     if(old?.dataset.page==="parent"||nav==="parent")rail.querySelector(".rail-bottom").innerHTML=modeLink;
   }
   const main=app.querySelector(".guardian-main");
   main.setAttribute("aria-label",pages[nav][0]);
   main.querySelector(".page-name").outerHTML=heading;
   swapPanel(main,body,detail?"health":nav);
   return;
 }
 const status=`<div class="auth-status">${stateBadge(auth,"success","shield")}<span>${model.isAdult?"儿童限制已暂停":"离开后自动锁定"}</span></div>`;
 return `<div class="status" aria-hidden="true"></div>
 <main class="guardian-work">
   <nav class="guardian-rail surface" aria-label="家长设置导航">
    <div class="identity"><img alt="" src="${assets.mark}"><div><b>HaloKids</b><small>家长设置</small></div></div>
    ${parentNav.map(key=>`<button type="button" class="nav-button" data-page="${key}" ${key===nav?'aria-current="page"':""}>${chip(pages[key][1],pages[key][2])}<span>${pages[key][0]}</span></button>`).join("")}
    <div class="rail-bottom">${modeLink}</div>
   </nav>
   <section class="guardian-main" aria-label="${pages[nav][0]}">
     <header class="guardian-heading">
       ${heading}
       <div class="parent-tools"><div class="toolbar">${lockedAction()}</div>${status}</div>
     </header>
     ${body}
   </section>
 </main>`;
}
function circleReading(percent,color="#176ade"){
  return illustration("0 0 112 112",`<circle cx="56" cy="56" r="48" fill="#fff8" stroke="#bcd6f1" stroke-width="10"/>
    <circle cx="56" cy="56" r="48" fill="none" stroke-width="10" stroke="${color}" pathLength="100" stroke-dasharray="${percent} 100" transform="rotate(-90 56 56)" stroke-linecap="round"/>`,"ring");
}
function allowance(){
 const total=model.daily+model.dailyExtra;
 return {total,remaining:model.remaining};
}
function overview(){
 const allowed=model.counts?Object.values(model.counts).reduce((a,b)=>a+b,0):model.assignments.filter(entry=>entry!=="none").length;
 const {total,remaining}=allowance();
 const grantCount=model.grants.filter(Boolean).length;
 return `<section class="surface dashboard">
  <div class="usage-ring">${circleReading(remaining*100/Math.max(1,total))}${art(false)}</div>
  <div class="available"><p>今日剩余</p><strong class="value-number">${remaining}<small>分钟</small></strong><small>今日总额度 ${total} 分钟</small></div>
  <div class="stat"><p>单次时长</p><strong>${model.session}<small>分钟</small></strong></div>
  <div class="stat"><p>每次休息</p><strong>${model.restMinutes}<small>分钟</small></strong></div>
  ${btn("增加时间",{icon:"plus",style:"primary",action:"go-add"})}
 </section>
 <div class="split-cards">
 ${panel("儿童桌面",stack([
    row("应用与分组",{icon:"grid",tone:"sky",value:allowed+" 个可用",page:"apps"}),
    row("使用时间",{icon:"timer",value:model.window?model.from+" – "+model.to:"全天可用",page:"time"}),
    row("答题加时",{icon:"spark",tone:"peach",value:model.quizEnabled?"每轮 "+model.bonus+" 分钟":"已关闭",page:"quizRules"}),
    row("语音提醒",{icon:"speaker",tone:"rose",value:"已开启 "+model.voice.filter(Boolean).length+" 项",page:"voice"})]))}
 ${panel("平板状态",stack([
    row("默认桌面",{value:["selected","mismatch"].includes(model.homeHealth)?"待验证":model.grants[1]?"已设为默认":"未设为默认",icon:"home",tone:"mint",sheet:"defaultHome"}),
    row("桌面与恢复",{value:grantCount+" / 5 项",icon:"shield",tone:"mint",page:"system"}),
    row("密码恢复码",{value:model.recoveryEnabled?"已启用":"未启用",icon:"key",tone:"peach",sheet:model.recoveryEnabled?"recoveryManage":"recoveryNew"}),
    row("反馈与更新",{value:"v"+model.version,icon:"info",tone:"sky",page:"feedback"})]))}
 </div>
 <section class="surface help-line">${gem(model.isAdult?"kids":"person",model.isAdult?"mint":"sky")}<div><h3>${model.isAdult?"交还给孩子":"家长也要用平板？"}</h3><p>${model.isAdult?"立即恢复儿童分组、用时和提醒。":"切换后可以打开全部应用，不会扣除孩子的时间。"}</p></div>
 ${model.isAdult?btn("切回儿童模式",{action:"lock-now",style:"soft",icon:"kids"}):btn("家长模式",{page:"adultConfirm",style:"soft",icon:"exchange"})}</section>`;
}
function banner(illustration,title,detail,child=""){
 return `<section class="surface help-line">${illustration}<div><h3>${title}</h3><p>${detail}</p></div>${child}</section>`;
}
function systemSettings(){
 const disconnected=model.disconnected;
 const problem=disconnected||model.homeHealth==="mismatch"||model.homeHealth==="missing";
 const ready=model.grants[1]&&model.homeHealth!=="mismatch"&&model.homeHealth!=="missing";const pending=model.homeHealth==="selected";
 const count=model.grants.filter(Boolean).length;
 return `${banner(gem(disconnected?"shield":"home",problem?"peach":ready?"mint":"sky"),disconnected?"自动返回服务未连接":model.homeHealth==="mismatch"?"已选 HaloKids，Home 仍指向其他入口":pending?"已选择 HaloKids，请验证返回位置":ready?"已设为默认桌面":"当前未设为默认桌面",disconnected?"已授权，但暂时不能自动返回。":model.homeHealth==="mismatch"?"请先选原桌面，再选 HaloKids，按 Home 键验证。":pending||ready?"按 Home 键试一次，确认实际返回的位置。":"按 Home 键可能会回到系统桌面，仍可从应用图标进入。",btn("儿童守护",{icon:"shield",sheet:"childProtection",style:"soft"})+btn(disconnected?"检查服务":model.homeHealth==="mismatch"?"重新选择":"检查桌面",disconnected?{icon:"rotate",style:"primary",sheet:"reconnect"}:model.homeHealth==="mismatch"?{icon:"rotate",style:"primary",sheet:"defaultHome"}:{icon:"activity",style:"primary",page:"checkHome"}))}
 <div class="split-cards">
 ${panel("系统权限",stack([
   row("默认桌面",{icon:"home",tone:"sky",value:pending||model.homeHealth==="mismatch"?"待验证":ready?"已设为默认":"未设为默认",sheet:"defaultHome"}),
   row("无障碍自动返回",{icon:"shield",tone:"mint",value:disconnected?"未连接":model.grants[2]?"已连接":"待授权",sheet:disconnected?"reconnect":model.grants[2]?"switchAccess":"access"}),
   row("使用情况访问权",{icon:"activity",value:model.grants[3]?"已允许":"待授权",sheet:"usage"}),
   row("上层显示权限",{icon:"layers",tone:"sky",value:model.grants[4]?"已允许":"待授权",sheet:"display"}),
   row("通知权限",{icon:"bell",tone:"peach",value:model.notifications?"已开启":model.grants[0]?"已关闭":"待授权",sheet:"notifications"}),
 ]),{meta:stateBadge(count+" / 5")})}
 ${panel("恢复与检查",stack([
    row("权限引导",{icon:"check",tone:"sky",value:"按需选择",page:"permissionPlan"}),
    row("预览休息页",{icon:"eye",tone:"mint",sheet:"restPreview"}),
    row("切回系统桌面",{icon:"exchange",tone:"lilac",sheet:"switchHome"}),
    row("密码恢复码",{icon:"key",tone:"peach",value:model.recoveryEnabled?"已启用":"可选",sheet:model.recoveryEnabled?"recoveryManage":"recoveryNew"}),
    row("电脑辅助检查",{icon:"computer",tone:"sky",value:"高级",page:"advanced"})
 ]))}
 </div>${note((model.grants[4]?"到点尝试显示休息页。":"跨应用显示休息页需要上层显示权限。")+
 (!model.switchProtection?"防跳过未开启，可在「儿童守护」里设置。":model.isAdult?"家长模式已暂停防跳过。":!model.grants[2]?"防跳过需连接无障碍自动返回。":!model.grants[3]?"允许使用情况访问可辅助防跳过。":!model.switchArmed?"回到儿童首页后开始守护。":"防跳过已开启，系统限制可能影响效果。"),"", "layers")}`;
}
function timeSettings(){
 const a=model.from.split(":").map(Number),b=model.to.split(":").map(Number),pct=x=>(60*x[0]+x[1])/14.4;
 const start=pct(a),end=pct(b);
 const strip=(l,w)=>`<i style="left:${l}%;width:${w}%"></i>`;
 return `<section class="surface day-schedule">
 <div><h2>${model.window?model.from+" – "+model.to:"全天可用"}</h2><p>${model.window&&start>end?"当天开始，次日结束":"每天可用时段"}</p></div>
 <div class="day-track"><div>${!model.window?strip(0,100):start>end?strip(0,end)+strip(start,100-start):strip(start,end-start)}</div>
 <footer>${["00:00","06:00","12:00","18:00","24:00"].map(t=>`<span>${t}</span>`).join("")}</footer></div></section>
 <div class="split-cards">
 ${panel("时长与休息",stack([
    row("单次时长",{icon:"timer",tone:"sky",value:model.session+" 分钟",sheet:"session"}),
    row("休息时长",{icon:"cup",tone:"mint",value:model.restMinutes+" 分钟",sheet:"restMinutes"}),
    row("每日上限",{icon:"calendar",tone:"peach",value:model.daily+" 分钟",sheet:"daily"}),
 ]))}
 ${panel("可用时段",stack([
    row("限制使用时段",{icon:"clock",checked:model.window,action:"toggle",parameter:"window"}),
    row("开始时间",{icon:"sun",tone:"peach",value:model.window?model.from:"不限",sheet:"from",disabled:!model.window}),
    row("结束时间",{icon:"moon",value:model.window?model.to:"不限",sheet:"to",disabled:!model.window}),
 ]))}
 </div>${banner(gem("pause","mint"),"回到儿童首页暂停计时","从应用小屋打开应用时继续这一段。",btn("完整规则",{icon:"info",style:"soft",sheet:"timeRules"}))}`;
}
function timeChoicePage(){
 return topBar(btn("返回首页",{icon:"back",action:"lock-now"}))+`<main class="center-screen"><section class="surface add-time">
 <div>${gem("plus","mint")}<h1>增加时间</h1><p>只调整今天，保存后自动锁定。</p></div>
 ${stack([
 row("今日总时间",{icon:"calendar",tone:"sky",detail:"增加今天的总额度",value:allowance().remaining+" 分钟剩余",sheet:"creditDay"}),
 row("单次时间",{icon:"timer",tone:"lilac",detail:"延长本段，或另开一段",value:model.segmentText,sheet:"creditSession"}),
 row("休息时间",{icon:"cup",tone:"mint",detail:"增加当前或下次休息时长",value:model.restText,sheet:"creditRest"})])}
 </section></main>`;
}
function healthPage(page){
 const selected=model.permissionsSelected.map((v,i)=>v?i:-1).filter(i=>i!==-1);
 if(page==="permissionPlan"){
 return `${banner(gem("shield","mint"),"先选择，再逐项确认","只申请勾选的项目。随时可以跳过，系统设置中可以撤销。",stateBadge("选中 "+selected.length+" 项"))}
 <section class="surface panel access-list">${stack(permissions.map((item,i)=>row(item.title,{icon:item.icon,tone:item.tone,checked:model.permissionsSelected[i],detail:["在其他应用里收到休息通知","按 Home 键回到 HaloKids","默认识别桌面。防跳过另行启用，不读取屏幕内容","到点及开启防跳过时在本机核对前台应用","到点时尝试在应用上方显示休息页"][i],value:model.grants[i]?"已允许":"",action:"pick-access",parameter:i})))}</section>
 <div class="plan-foot">${btn("查看授权说明",{icon:"info",sheet:"privacy",style:"plain"})}${btn("开始设置",{style:"primary",icon:"arrow",sheet:"consent",disabled:!selected.length})}</div>`;
 }
 if(page==="advanced"||page==="advancedResult"){
 const results=page==="advancedResult";
 return `${banner(gem(results?"activity":"computer","sky"),results?"已完成本机检查":"仅供家长排查兼容性问题",results?"仅核对此平板，实际按键和开机行为需手动确认。":"通常不需要电脑。仅在默认桌面设置失败时考虑使用。",btn(results?"再次检查":"了解 ADB",{sheet:results?"adbConsent":"adbExplain",icon:"info",style:"soft"}))}
 <div class="split-cards">
 ${results?panel("桌面检查",stack([row("系统桌面候选",{icon:"grid",value:model.candidate}),row("系统当前选择",{icon:"check",value:model.role==="HaloKids"||model.grants[1]?"HaloKids":"未设为默认",tone:"mint"}),row("系统 Home 解析",{icon:"home",value:model.resolved,tone:"peach"})])):
 panel("在平板上准备",stack([row("开发者选项",{icon:"settings",detail:model.developer?"已开启，请留意调试授权":"由设备持有人手动开启",sheet:"developer"}),row("只连接自己的电脑",{icon:"computer",detail:"核对设备和调试授权提示",sheet:"connect"}),row("完成后关闭调试",{icon:"shield",tone:"mint",detail:"拔线并撤销调试授权",sheet:"revokeDebug"})]))}
 ${results?panel("建议操作",stack([row("重新选择默认桌面",{icon:"home",sheet:"homePicker"}),row("核对 Home 键行为",{icon:"activity",page:"checkHome"}),row("结束并关闭调试",{icon:"lock",tone:"mint",sheet:"revokeDebug"})])):
 panel("这次会检查什么",stack([row("默认桌面与候选项",{icon:"home",tone:"sky",detail:"核对系统选择和实际入口"}),row("HaloKids 权限状态",{icon:"shield",tone:"mint",detail:"不更改设置，不授予权限"}),row("设备与系统版本",{icon:"tablet",tone:"peach",detail:"仅本机显示，不上传"})]))}
 </div><div class="plan-foot">${btn("返回桌面与恢复",{page:"system",icon:"back"})}${results?btn("查看诊断信息",{sheet:"diagnostics",style:"primary",icon:"copy"}):btn("检查这台平板",{sheet:"adbConsent",style:"primary",icon:"activity"})}</div>`;
 }
 const normal=page==="checkHome", pass=page==="checkPass",missing=page==="checkMissing",mismatch=page==="checkMismatch";
 const title=pass?"Home 键能回到 HaloKids":missing?"系统未列出 HaloKids":mismatch?"按 Home 后仍打开其他桌面":"按一次 Home 键，看看回到哪里";
 const copy=pass?"下次重启解锁后，再确认一次实际出现的桌面。":missing?"当前未设为默认桌面。仍可通过应用图标打开。":mismatch?"先选回原桌面，再选 HaloKids。按 Home 键验证，重启解锁后再试一次。":"如果打开了其他桌面，请从应用图标返回这里。";
 return `${banner(gem(pass?"check":normal?"home":"info",pass?"mint":normal?"sky":"peach"),title,copy)}
 <div class="split-cards status-pair">
 ${panel("分开核对三项",stack([
 row("桌面候选",{value:missing?"列表没有此项":model.candidate,icon:"grid",tone:"sky",sheet:"candidateHelp"}),
 row("系统选择",{value:model.role==="HaloKids"||model.grants[1]?"HaloKids":"未设为默认",icon:"home",tone:"lilac",sheet:"homePicker"}),
 row("实际返回",{value:pass?"HaloKids":mismatch?"其他桌面":"待确认",icon:"activity",tone:pass?"mint":"peach",sheet:"verifyBehavior"})]))}
 ${panel(normal?"实际看到的是":pass?"接下来":"可以尝试",stack(normal?[
 row("回到 HaloKids",{icon:"check",tone:"mint",action:"home-result",parameter:"pass"}),
 row("选过了，还是回到系统桌面",{icon:"exchange",action:"home-result",parameter:"mismatch"}),
 row("列表中没有 HaloKids",{icon:"minusCircle",tone:"peach",action:"home-result",parameter:"missing"})]:[
 pass?row("开机与解锁说明",{icon:"lock",sheet:"bootHelp"}):row("打开系统桌面设置",{icon:"external",sheet:"homePicker"}),
 row("从应用图标进入",{icon:"grid",tone:"mint",sheet:"iconEntry"}),
 row("设备兼容性反馈",{icon:"mail",tone:"peach",sheet:"diagnostics"})]))}
 </div><div class="plan-foot">${btn("电脑辅助检查",{page:"advanced",icon:"computer"})}
 ${pass?btn("完成",{icon:"check",page:"system",style:"primary"}):btn(normal?"选择默认桌面":"重新检查",normal?{sheet:"homePicker",style:"primary",icon:"home"}:{page:"checkHome",style:"primary",icon:"rotate"})}</div>`;
}
