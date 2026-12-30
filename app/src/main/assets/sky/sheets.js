const numeric = {
  session: {title:"单次时长", label:"每段可用时间", key:"session", unit:"分钟", min:1, max:180, presets:[5,15,20,30,45], icon:"clock"},
  restMinutes:{title:"休息时长", label:"每次休息", key:"restMinutes", unit:"分钟", min:1, max:120, presets:[5,10,15,20], icon:"cup"},
  daily:{title:"每日上限", label:"一天的总额度", key:"daily", unit:"分钟", min:1, max:720, presets:[30,60,90,120], icon:"calendar"},
  count:{title:"每轮题量", label:"每轮题目数量", key:"count", unit:"道", min:1,max:8,presets:[1,3,5,8],icon:"grid"},
  target:{title:"达标标准", label:"至少答对", key:"target", unit:"道", min:1,max:8,presets:[1,2,3,4],icon:"check"},
  bonus:{title:"每轮加时", label:"答题达标后奖励", key:"bonus", unit:"分钟", min:1,max:30,presets:[1,3,5,10],icon:"plus"},
  awards:{title:"每天奖励次数", label:"一天最多获得", key:"awards", unit:"次", min:1,max:8,presets:[1,2,3,5],icon:"star"},
  creditDay:{title:"增加今日总时间", label:"增加的分钟数", key:"dailyExtra", unit:"分钟", min:1,max:1440,presets:[5,15,30],icon:"calendar",credit:true, description:"为今天增加总额度，保留单次时长和原休息安排。"},
  creditSession:{title:"增加单次时间",label:"增加的分钟数",key:"sessionExtra",unit:"分钟",min:1,max:1440,presets:[5,15,30],icon:"clock",credit:true,description:"延长当前这一段。休息中或时段关闭时，家长也可以另开一段。"},
  creditRest:{title:"增加休息时间",label:"增加的分钟数",key:"restExtra",unit:"分钟",min:1,max:1440,presets:[5,15,30],icon:"cup",credit:true,description:"正在休息时立即延长，否则加到今天下一次休息。"},
};
const limitsFor = id => id === "target" ? model.count : numeric[id].max;
const ok = (label="完成", action="close-sheet", value, icon="check") =>
  btn(label,{ style:"primary", action, value, icon });
const cancel = (label="取消") => btn(label,{ action:"close-sheet" });
const sheetBody = (text) => `<p>${esc(text)}</p>`;
const readout = (label, text) => `<div class="form-field"><span>${label}</span><code class="code-sample">${esc(text)}</code></div>`;
const field = (label, key, type="text", more={}) => `<label class="form-field"><span>${label}</span>
  <input${attrs({id:key,name:key,type,autocomplete:"off",...more})}></label>`;
const message = () => '<div class="pin-error" id="form-message" role="status"></div>';
const options = {
  age: ["1–3 岁","4–6 岁","7–9 岁","10 岁以上"],
  subject: ["混合","认识图卡","数与运算","找规律","生活应用"],
};
const sheets = {};
for (const [key,entry] of Object.entries(numeric)) {
  sheets[key] = {
    title:entry.title, icon:entry.icon,
    body:() => {
      const max = limitsFor(key);
      return (entry.description ? sheetBody(entry.description) : "")
        + `<div class="form-field"><label for="numeric-value">${entry.label}</label><span class="step-choice"><button type="button" class="btn" aria-label="减少" data-action="step-entry" data-value="-1">${glyph("minus")}</button><span class="unit">
           <input id="numeric-value" type="number" inputmode="numeric" min="${entry.min}" max="${max}"
             value="${entry.credit ? 5 : model[entry.key]}"><span>${entry.unit}</span>
         </span><button type="button" class="btn" aria-label="增加" data-action="step-entry" data-value="1">${glyph("plus")}</button></span></div>
         <div class="presets">${entry.presets.filter(preset => preset <= max).map(preset =>
            btn(preset + " " + entry.unit,{ action:"amount",value:preset,style:preset===(entry.credit?5:model[entry.key])?"primary small":"soft small" })).join("")}</div>
         <p>可输入 ${entry.min} 至 ${max} ${entry.unit}。</p>${message()}`;
    },
    footer:() => cancel() + ok(entry.credit ? "保存加时" : "保存","save-number",key),
  };
}
for (const [key,title,icon] of [["age","年龄 / 难度","person"],["subject","科目","book"]]) {
  sheets[key] = {
    title, icon, body:() => `<div class="choice-list" role="radiogroup" aria-label="${title}">
      ${options[key].filter(x => key !== "subject" || model.age !== "1–3 岁" || x !== "生活应用").map(value =>
        choice(key==="subject"?subjectTitle(value):value,{ value,selected:model[key] === value })).join("")}
    </div>`,
    footer:() => cancel("关闭"),
  };
}
for (const [key, title, icon] of [["from","开始时间","sun"],["to","结束时间","moon"]]) {
  sheets[key] = {
    title, icon, body:() => {
      const [hour, minute] = model[key].split(":");
      return `<div class="split-cards">
        ${field("小时","schedule-hour","number",{inputmode:"numeric",min:0,max:23,value:hour})}
        ${field("分钟","schedule-minute","number",{inputmode:"numeric",min:0,max:59,value:minute})}
      </div><div class="presets">
        ${["07:00","16:00","18:00","20:00","20:30"].map(t => btn(t,{action:"time-preset",value:t,style:"soft small"})).join("")}
      </div>${note("开始时间晚于结束时间时，可用时段跨过午夜。")}${message()}`;
    },
    footer:() => cancel() + ok("保存","save-time",key),
  };
}

function information(title, icon, body, footer) {
  return { title, icon, body, footer: footer ?? (() => ok("知道了")) };
}

Object.assign(sheets, {
  sample: information("试做题目","spark",()=>{
    const q=modalData.question;
    return `<div class="sample-caption">${esc(model.age)} · ${esc(subjectTitle(model.subject))} · 不计分，不占奖励次数</div>
      ${questionTitle(q)}
      <div class="answer-grid">${q.answers.map(([image,label,id],i)=>
        `<button class="answer" type="button" aria-pressed="false" data-action="sample-answer" data-value="${i}">
        ${modalData.textualQuiz?`<strong class="number-answer">${esc(image)}</strong>`:cardPicture(image,label,id)+`<strong>${esc(label)}</strong>`}</button>`).join("")}</div>
      <p class="sample-feedback" aria-live="polite">点选答案，看看解题方法。</p>`;
  },()=> (modalData.voiceOn?btn("听题目",{icon:"speaker",action:"sample-read"}):"")+btn("换一题",{icon:"rotate",action:"sample",style:"primary"})),
  assign: information("选择应用分组","tiles",assignmentContent,() => ok("完成")),
  timeRules: information("完整计时规则","info",() => stack([
    row("开始",{icon:"play",detail:"从小屋打开允许的应用时计时。"}),
    row("暂停",{icon:"pause",detail:"回到 HaloKids 儿童首页时暂停。再次打开应用后继续该段。"}),
    row("规则顺序",{icon:"clock",detail:"先看可用时段，再看每日额度、休息和本段余额。跨日刷新每日额度，未完成的休息继续。"}),
    row("家长单次加时",{icon:"plus",detail:"可单独批准本次观看，允许越过禁用时段，今日余额不足时自动补足。答题奖励不能越过这些限制。"}),
    row("备用提醒",{icon:"bell",detail:"应用内使用前台倒计时，普通闹钟备用。系统限制后台时提醒可能延迟。"}),
    row("关屏与系统页面",{icon:"moon",detail:"未回到 HaloKids 时，本段继续计时，最多计到本段截止。"}),
  ])),
  quizHelp: information("答题规则","spark",() => stack([
    row("分龄题库",{icon:"book",detail:"每个年龄段 1,000 题。混合覆盖该年龄段的全部科目，指定科目后只出该类题。低龄题请家长陪同。"}),
    row("每次休息一轮",{icon:"cup",detail:"孩子符合条件时，可以从休息页进入挑战。"}),
    row("达标后加时",{icon:"star",detail:"奖励在下次打开应用时使用。"}),
    row("每天的奖励上限",{icon:"calendar",detail:"奖励受今日额度和可用时段限制，余额不足时会缩短。"}),
    row("挑战中途结束",{icon:"moon",detail:"休息结束或进入禁用时段会收起未完成的挑战。每轮只结算一次。"}),
  ])),
  defaultHome: information("默认桌面","home",() =>
    stateBadge(["selected","mismatch"].includes(model.homeHealth)?"已选择 · 待验证":model.grants[1] ? "已设为默认" : "当前未设为默认桌面",model.homeHealth==="pass" ? "success" : "warn")
    + sheetBody(model.homeHealth==="mismatch"?"系统仍打开其他桌面。先选择原桌面，再回到系统桌面设置选 HaloKids，按 Home 键验证。":"在 Android 的桌面选择器里选 HaloKids，再按系统 Home 键检查。")
    + stack([row("选了但没有生效",{icon:"activity",tone:"peach",page:"checkMismatch"}),row("系统列表没有 HaloKids",{icon:"info",sheet:"homeUnavailable"}),row("没有弹出选择框",{icon:"minusCircle",sheet:"roleUnavailable"})]),
    () => ["mismatch","selected","pass"].includes(model.homeHealth)?btn("检查桌面",{page:"checkHome"})+btn("打开系统桌面设置",{action:"homeSettings",style:"primary",icon:"external"}):btn("打开系统桌面设置",{ action:"homeSettings",icon:"external" }) + btn("设为默认桌面",{ action:"request-permission",value:1,style:"primary",icon:"home" })),
  homeUnavailable: information("系统列表没有 HaloKids","info",() =>
    sheetBody("从 HaloKids 图标仍可打开儿童桌面。可用的默认桌面选项由平板系统提供。")
    + note("如需反馈，请在「反馈与更新」复制诊断信息。"),
    () => btn("从图标进入",{sheet:"iconEntry"})+(model.configured?btn("查看排查步骤",{page:"checkMissing",style:"primary"}):ok("继续引导"))),
  switchHome: information("切回系统桌面","home",() =>
    sheetBody("切回系统桌面时，HaloKids 会关闭自动返回。请在 Android 的选择器中选原来的系统桌面。"),
    () => cancel() + ok("打开系统桌面设置","switch-home","system","external")),
  childProtection: information("儿童守护","shield",() =>
    stack([
      row("防跳过",{icon:"exchange",tone:"sky",sheet:"switchGuard",
        value:!model.switchProtection?"未开启":model.isAdult?"家长模式":!model.grants[2]?"待连接":model.switchArmed?"守护中":"回到首页生效",
        detail:"从最近任务打开其他应用时，尝试返回小屋"}),
      row("防误卸载",{icon:"lock",tone:"mint",sheet:"removalGuard",
        value:model.adminActive?"已激活":model.adminAvailable?"未开启":"系统不支持",
        detail:"卸载前先由系统确认停用设备管理应用"})
    ]) + note("家长模式暂停防跳过。系统设置、电话等入口仍可使用。普通安装不能锁死系统导航。"),
    ()=>ok("完成")),
  switchGuard: information("防跳过","exchange",() =>
    sheetBody("回到儿童首页后，只允许继续使用从小屋打开、正在计时的应用。从最近任务进入其他受守护应用时，尝试回到 HaloKids。") +
    note("需启用「HaloKids 自动返回」。如已允许使用情况访问，守护时还会定期核对近期的前台切换。仅在本机判断，不读取屏幕内容或保存使用记录。分屏或系统限制可能影响返回。"),
    ()=>cancel()+(model.switchProtection?btn("关闭防跳过",{action:"protect",value:"switchOff"}):"")+
      (!model.switchProtection?ok(model.grants[2]?"同意并开启":"同意并去授权","protect","switchOn"):
        !model.grants[2]?ok("检查连接","protect","switchOn"):"")),
  removalGuard: information("防误卸载","lock",() =>
    sheetBody("启用后，普通卸载前需先停用 HaloKids 设备管理应用。此功能不申请锁屏、更改密码或清除设备数据。")+
    note(model.adminAvailable?"可在此关闭，也可在系统设置中搜索「设备管理应用」并停用。系统可能允许停用后直接卸载。":"这台平板不提供设备管理功能。"),
    ()=>cancel()+(model.adminActive?ok("确认停用","protect","adminOff"):model.adminAvailable?ok("前往系统确认","protect","adminOn","external"):"")),
  access: information("无障碍自动返回","shield",() =>
    sheetBody("允许后，孩子误入其他系统桌面时，HaloKids 会尝试拉回儿童首页。可在「儿童守护」另开防跳过，仅在本机核对应用窗口标识。")
    + note("在系统设置启用「HaloKids 自动返回」，然后回一次儿童首页。"),
    () => cancel() + ok(model.grants[2] ? "关闭自动返回" : "同意并打开设置",
      model.grants[2] ? "disable-access" : "request-permission",2,"external")),
  usage: information("使用情况访问权","activity",() =>
    sheetBody(permissions[3].detail) + stateBadge(model.grants[3] ? "已允许" : "待授权",model.grants[3] ? "success" : "warn"),
    () => cancel() + ok("打开系统设置","request-permission",3,"external")),
  display: information("上层显示权限","layers",() =>
    sheetBody(permissions[4].detail) + btn("预览休息页",{ sheet:"restPreview",icon:"eye",style:"soft" }),
    () => cancel() + ok("打开系统设置","request-permission",4,"external")),
  notifications: information("通知权限","bell",() => stack([
    row("开启跨应用休息通知",{icon:"bell",sheet:"notificationSwitch"}),
    row("关闭跨应用休息通知",{icon:"close",action:"notification-off"}),
    row("系统通知权限",{icon:"external",action:"request-permission",parameter:0}),
  ])),
  notificationSwitch: information("跨应用休息通知","bell",() => sheetBody("到点时可从通知进入休息页。Android 可能会要求允许 HaloKids 发送通知。"),
    () => cancel() + ok("开启通知","request-permission",0,"bell")),
  restPreview: information("预览休息页","eye",() =>
    `<div class="inline" style="justify-content:space-between;gap:15px"><div class="stack">
       <h3>休息一下</h3><strong class="rest-time" style="font-size:var(--f48)">05:00</strong>
       <p>看看远处，伸个小懒腰。</p></div><div style="width:105px;flex:none">${art(true)}</div></div>
     ${note("这是效果示例，不扣时间。")}`,
    () => cancel("关闭") + btn("查看完整休息页",{ action:"preview",style:"strong-blue",icon:"arrow" })),
  forgot: information("忘记密码？","key",() => stack([
    row("用恢复码重设密码",{ icon:"key", sheet:"recoveryForm" }),
    row("查看其它恢复步骤",{ icon:"info",sheet:"recoveryHelp" }),
  ]),() => cancel("关闭")),
  recoveryHelp: information("家长恢复路径","info",() => stack([
    row("保存过恢复码",{icon:"key",detail:"在家长验证里用恢复码重设密码。恢复码只能用一次。",sheet:current.startsWith("pin")&&model.configured?"recoveryForm":null}),
    row("切回系统桌面",{icon:"home",detail:"在系统无障碍设置关闭 HaloKids 自动返回，再选择原系统桌面。"}),
    row("没有恢复码",{icon:"info",detail:"从平板的应用设置清除 HaloKids 数据后重新设置。清除会删除密码、分组和规则。"}),
  ])),
  recoveryNew: information("保存一次性恢复码","key",() =>
    sheetBody("请把恢复码存到只有家长能访问的地方。可用它重设密码并保留家庭规则。")
    + readout("一次性恢复码",modalData.code) + note("启用后，HaloKids 不会再次显示这组恢复码。"),
    () => cancel() + ok("已保存，启用恢复码","enable-recovery")),
  recoveryManage: information("密码恢复码","key",() =>
    stateBadge("已启用","success","check") + stack([
      row("重新生成恢复码",{icon:"rotate",sheet:"recoveryNew"}),
      row("关闭恢复码",{icon:"close",sheet:"recoveryOff"}),
    ]), () => cancel("关闭")),
  recoveryOff: information("关闭恢复码？","lock",() =>
    sheetBody("保存过的恢复码将失效。仍可在家长设置重新启用。"),
    () => cancel() + btn("关闭恢复码",{ action:"disable-recovery",style:"danger" })),
  recoveryForm: information("用恢复码重设密码","key",() =>
    sheetBody("重设后会保留分组、时长和答题记录。")
    + field("一次性恢复码","recovery-token","text",{placeholder:"输入之前保存的恢复码",maxlength:64})
    + `<div class="split-cards">${field("新密码","new-password","password",{inputmode:"numeric",maxlength:6})}
      ${field("确认新密码","new-password-again","password",{inputmode:"numeric",maxlength:6})}</div>` + message(),
    () => cancel() + ok("重设密码","recover-password")),
  contacts: information("联系作者","mail",() =>
    `<div class="contact-grid">
      ${[["微信","contactWeChat"],["抖音","contactDouyin"],["小红书","contactRed"]].map(([label,key]) =>
        `<button type="button" data-open="${key}" aria-label="放大${label}二维码">
          <img class="mini-qr" alt="${label}二维码" src="${assets[key]}"><strong>${label}</strong>
        </button>`).join("")}</div>
      ${stack([row("1227888560@qq.com",{icon:"mail",value:"复制邮箱",action:"copy",parameter:"mail"})])}`,
    () => cancel("关闭")),
  installPermission: information("允许安装更新","download",() =>
    sheetBody("Android 首次需要允许 HaloKids 安装应用。授权后回到 HaloKids，再点「安装更新」。"),
    () => cancel() + ok("打开系统设置","allow-install",null,"external")),
  diagnostics: information("复制诊断信息","copy",() =>
    `<p>复制后，可自行决定在 GitHub 反馈里粘贴哪些内容。</p>
      <code class="code-sample diagnostics">${esc(model.diagnostics)}</code>
      ${note("请先检查内容，勿附带密码、儿童资料或私人照片。")}`,
    () => cancel("关闭") + ok("复制诊断信息","copy","diagnostics","copy")),
  githubFeedback: information("GitHub 反馈","external",() =>
    sheetBody("在问题模板里填写系统版本和复现步骤，再按需粘贴诊断信息。")
    + btn("打开 HaloKids 问题模板",{action:"github",icon:"external",style:"primary"}),
    () => cancel("关闭") + ok("复制反馈地址","copy","link","copy")),
});
for (const [id,title] of [
  ["payWeChat","微信收款码"],["payAlipay","支付宝收款码"],["contactWeChat","微信二维码"],
  ["contactDouyin","抖音二维码"],["contactRed","小红书二维码"],
]) {
  sheets[id] = information(title,"eye",
    () => `<img class="full-qr" alt="${esc(title)}" src="${assets[id]}">`,
    () => id.startsWith("contact") ? btn("返回联系方式",{sheet:"contacts",icon:"back"}) + cancel("关闭") : cancel("关闭"));
}

function renderOverlay(focus) {
  app.inert = !!opened;
  if (!opened) { overlay.replaceChildren(); return; }
  const sheet = sheets[opened];
  overlay.innerHTML = `<div class="modal-scrim">
    <section class="modal ${opened === "contacts" || opened === "sample" ? "wide" : ""}"
      data-sheet="${opened}" role="dialog" aria-modal="true" aria-labelledby="modal-title">
      <header class="modal-header">${chip(sheet.icon ?? "layers", ({heart:"rose",cup:"mint",shield:"mint",key:"peach",sun:"peach",star:"peach",spark:"peach",moon:"lilac",clock:"lilac",timer:"lilac"})[sheet.icon]||"sky")}
        <h2 id="modal-title" tabindex="-1">${esc(sheet.title)}</h2>
        <button class="close" type="button" aria-label="关闭弹窗" data-action="close-sheet">${glyph("close")}</button>
      </header>
      <div class="modal-content scroll">${sheet.body()}</div>
      <footer class="modal-actions">${sheet.footer()}</footer>
    </section>
  </div>`;
  if (focus) overlay.querySelector("#modal-title").focus({ preventScroll:true });
}

function reportError(text, id) {
  const hint = overlay.querySelector("#form-message");
  if (hint) hint.textContent = text;
  if (id) {
    const input = overlay.querySelector("#" + id);
    input?.setAttribute("aria-invalid","true");
    input?.focus();
  }
}

Object.assign(sheets,{
 privacy:information("权限与隐私","shield",()=>stack([
 row("默认桌面",{icon:"home",detail:"改变按 Home 键打开的入口。可在系统里改回原桌面。"}),
 row("通知与上层显示",{icon:"layers",detail:"用于跨应用提醒。未开启时，回到儿童桌面仍会执行休息规则。"}),
 row("使用情况与无障碍",{icon:"shield",detail:"只在本机判断应用和桌面窗口，不读取屏幕内容。服务可以随时停用。"})
 ])),
 consent:information("确认需要的项目","shield",()=>sheetBody("接下来会逐项打开系统授权页面，允许或拒绝由你决定。")+
  `<div class="tag-list">${permissions.filter((p,i)=>model.permissionsSelected[i]).map(p=>stateBadge(p.title,"neutral",p.icon)).join("")}</div>`+
  note("拒绝相应权限可能影响 Home 返回、跨应用提醒或自动返回。普通安装无法锁住系统导航。","warm"),()=>cancel()+btn("同意并逐项设置",{action:"start-selected",style:"primary",icon:"check",disabled:!model.permissionsSelected.some(Boolean)})),
 candidateHelp:information("在哪里找桌面选项","grid",()=>sheetBody("打开平板的系统设置，搜索「默认应用」，再查看「桌面」或「主屏幕应用」。各品牌的名称略有不同。")+
 stack([row("系统列表没有 HaloKids",{icon:"info",page:"checkMissing"}),row("系统没有弹出选择框",{icon:"minusCircle",sheet:"roleUnavailable"})]),()=>cancel("关闭")+btn("查看选择器",{sheet:"homePicker",icon:"external",style:"primary"})),
 verifyBehavior:information("实际按键验证","home",()=>sheetBody("先按系统 Home 键或使用回到主屏的系统手势。回到这里后，选择你看到的结果。")+
 stack([row("回到 HaloKids",{icon:"check",tone:"mint",action:"home-result",parameter:"pass"}),row("选过了，仍回到系统桌面",{icon:"info",tone:"peach",action:"home-result",parameter:"mismatch"})]),()=>cancel("稍后验证")),
 bootHelp:information("开机后怎样检查","lock",()=>sheetBody("正常重启平板并完成首次解锁，查看系统是否进入 HaloKids。再按一次 Home 键，验证返回的桌面。")+note("Home 返回正常不代表开机也一定直达。开机行为由设备系统决定。")),
 iconEntry:information("从图标进入","grid",()=>`<div class="inline"><img class="mini-mark" alt="" src="${assets.logo}"><div><h3>HaloKids</h3><p>在原桌面或应用列表里点这枚星星。</p></div></div>`+sheetBody("没有设为默认时，Home 键仍可能回到原桌面。可打开 HaloKids 使用儿童小屋和本地规则。")),
 reconnect:information("恢复自动返回","shield",()=>stateBadge("已授权 · 服务未连接","warn")+sheetBody("重新打开系统无障碍设置，检查 HaloKids 自动返回服务。返回儿童首页后再检查一次连接。")+note("服务未连接时，误入其他桌面可能无法自动返回。"),()=>cancel("稍后")+ok("检查连接","recheck-service",null,"rotate")),
 accessDeclined:information("这项权限尚未开启","info",()=>sheetBody("可以先继续使用。从儿童首页进入允许的应用时会计时，回到首页后执行休息规则。")+note("其他应用上方可能不会自动显示休息页。","warm"),()=>cancel("稍后处理")+ok("查看系统选项","request-permission",4,"external")),
 roleUnavailable:information("没有桌面选择框","info",()=>sheetBody("系统未提供选桌面的对话框。可以再到默认应用设置里查看可用的桌面。")+note("如果没有 HaloKids，仍可点图标打开。"),()=>btn("没有找到",model.configured?{page:"checkMissing"}:{sheet:"homeUnavailable"})+btn("打开系统设置",{sheet:"homePicker",style:"primary",icon:"external"})),
 adbExplain:information("电脑辅助检查","computer",()=>sheetBody("ADB 是 Android 的调试工具。调试授权会让受信任的电脑获得较高的设备访问能力，只在自己的平板和电脑上短时使用。")+note("本机检查仅核对桌面状态，不会替你开启权限、改变桌面或接管设备。","warm")),
 developer:information("开发者选项","settings",()=>sheetBody("在系统设置中查找「开发者选项」。如未显示，部分设备可在「关于平板」中连续点按版本号 7 次，按系统提示验证身份。")+note("常规使用 HaloKids 无需开启。若设备策略不允许，请返回普通设置。"),()=>cancel("关闭")+btn("查看连接说明",{sheet:"connect"})+btn("打开开发者选项",{action:"developer",style:"primary"})),
 connect:information("核对电脑与平板","computer",()=>stack([
 row("使用自己的电脑",{icon:"computer",detail:"开启 USB 调试前先阅读系统警告。只连接你信任的电脑。"}),
 row("确认调试授权",{icon:"shield",detail:"核对提示中的电脑身份，不认识的连接要拒绝。"}),
 row("检查结束",{icon:"lock",detail:"关闭 USB 调试并撤销调试授权。"})
 ]),()=>cancel("关闭")+btn("关闭调试说明",{sheet:"revokeDebug",style:"primary"})),
 revokeDebug:information("结束调试","shield",()=>sheetBody("拔掉连接线，回到开发者选项，关闭 USB 调试。若不再需要其他已授权电脑，可撤销 USB 调试授权。")+note("撤销后，已授权的电脑再次连接时也需要重新确认。"),()=>btn("知道了",{page:"system",style:"primary",icon:"check"})),

 adbConsent:information("确认检查范围","shield",()=>sheetBody("读取这台平板的机型、系统版本、桌面入口和 HaloKids 权限状态。结果只在本机显示，不自动上传。")+
 note("本机检查不需要 USB 调试。电脑调试权限范围更广，请只授权自己的电脑。","warm")+
 row("我已了解检查范围与调试风险",{action:"toggle-check",checked:!!modalData.consent}),()=>cancel()+btn("选择检查设备",{style:"primary",icon:"tablet",action:"check-consent",disabled:!modalData.consent})),
 notConnected:information("未发现授权设备","computer",()=>sheetBody("请检查平板是否解锁、连接线能否传输数据，核对电脑身份后再决定是否允许调试。也可以使用本机检查。"),()=>btn("普通引导",{page:"permissionPlan"})+btn("本机检查",{sheet:"adbConsent",style:"primary"})),
 chooseTablet:information("选择检查设备","tablet",()=>choice("这台平板",{icon:"tablet",detail:"使用 Android 本机接口检查",selected:true,value:"local",action:"local"})+btn("电脑未发现设备",{sheet:"notConnected",style:"plain"}),()=>cancel()+btn("开始检查",{style:"primary",icon:"check",action:"local-check"})),
});
document.getElementById("scenery").innerHTML=wallpaper();
sheets.adultInfo=information("家长模式","person",()=>stack([
 row("本机全部应用",{icon:"grid",detail:"只在家长桌面展示，新装应用不会自动加入小屋。"}),
 row("不消耗儿童时间",{icon:"timer",detail:"儿童用时和答题奖励保持不变。休息按实际时间结束。"}),
 row("切回儿童模式",{icon:"kids",detail:"点右上角切回，或锁屏、重启。可用时段与每日额度按当前时间重新判断。"})
]),()=>cancel("知道了")+ok("切回儿童模式","lock-now",null,"lock"));
sheets.childPreview=information("儿童桌面预览","kids",()=>stack(["learn","story","play"].map(g=>row(groupInfo[g][0],{icon:groupInfo[g][1],tone:groupInfo[g][2],value:(model.counts?.[g]??model.assignments.filter(item=>item===g).length)+" 个应用"})))+note("回到儿童模式后，儿童分组、使用限额和提醒会立即生效。"),()=>cancel("关闭")+ok("切回儿童模式","lock-now",null,"kids"));
Object.assign(sheets,{
  quitChallenge: information("先休息一会儿？","cup",()=>sheetBody("现在结束会收起本轮挑战，这次休息不能再开始新的一轮。"),()=>btn("结束本轮挑战",{action:"end-challenge"})+ok("继续答题","close-sheet",null,"play")),
  appGone:information("应用入口有变化","folder",()=>sheetBody("应用可能更新、停用或已移除。请家长重新查看「应用与分组」。"),()=>ok("回到小屋","close-sheet",null,"home")),
  relock:information("家长设置已锁定","lock",()=>sheetBody("已离开设置或超过 3 分钟。再次验证后才能修改家庭规则。"),()=>btn("回到儿童桌面",{action:"lock-now"})+ok("重新验证","close-sheet",null,"lock")),
  lostDownload:information("更新包校验失败","shield",()=>sheetBody("下载的安装包未通过校验，已停止安装。原有设置不受影响。")+note("请重新下载或稍后再试。","warm"),()=>cancel("稍后")+ok("重新下载","download-update",null,"download")),
  noBrowser:information("无法打开反馈页面","external",()=>sheetBody("这台平板没有可用的浏览器。可以复制地址，在其他设备上提交问题。")+readout("GitHub 反馈地址","https://github.com/Null9797/HaloKids/issues/new/choose"),()=>cancel()+ok("复制地址","copy","link","copy")),
  voiceBlocked:information("听不到声音？","speaker",()=>stack([row("检查媒体音量",{icon:"speaker",detail:"请确认媒体音量已调高，并检查蓝牙耳机或音箱连接。"}),row("检查播报场景",{icon:"bell",detail:"分别开启需要的场景，家长模式会暂停儿童语音提醒。"})]),()=>cancel("关闭")+ok("重新试听","retry-listen",null,"play")),
  switchAccess:information("管理自动返回","shield",()=>stack([row("打开系统无障碍设置",{icon:"external",action:"request-permission",parameter:2}),row("关闭自动返回",{icon:"close",action:"disable-access"})])),
  firstHandoff:information("可以交给孩子了","kids",()=>sheetBody("孩子只能在小屋看到你选中的应用。请点按锁定按钮，退出家长设置。")+note("若未设为默认桌面，请从应用图标打开 HaloKids。"),()=>cancel("再检查一下")+ok("锁定并回到首页","finish-setup",null,"lock")),
});
