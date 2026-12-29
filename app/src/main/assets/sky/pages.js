function screenContent(page) {
  if (page==="home" || page==="paused") return childHome(page);
  if(page==="adultConfirm")return modeConfirm();
  if(page==="adult")return adultHome();
  if (page.startsWith("rest")) return restPage(page);
  if (page==="quiz") return quizPage();
  if (page.startsWith("result")) return resultPage(page);
  if (page.startsWith("pin")) return passwordPage(page);
  if (page.startsWith("guide")) return permissionGuide(page);
  if (page === "add") return timeChoicePage();
  if (page === "welcome") return welcomePage();
  if (page === "dataError") return errorPage();
  return guardianPage(page);
}

function restPage(page) {
  const timed = page === "rest"||page==="restOff";
  const closed = page === "restClosed";
  const canQuiz = page==="rest" ;
  const heading = closed ? "现在是休息时段" : timed ? "休息一下" : "今天先到这里";
  const time = timed ? duration(model.seconds) : closed ? `${model.from} – ${model.to}` : "明天再见";
  return topBar(btn("家长设置", { icon: "lock", style: "soft", page: "pin" }))
    + `<main class="center-screen rest-screen">
      <section class="surface feature feature-time" aria-label="休息页">
        <div class="feature-copy">
          <div class="rest-tag">${glyph("moon")}休息时间</div>
          <h1>${heading}</h1>
          <p>${timed ? "离下次使用还有" : closed ? "到了可用时段，可以再打开应用。" : "今天的使用时间已经用完。"}</p>
          <strong class="rest-time${timed ? "" : " long"}">${esc(time)}</strong>
          ${timed ? meter(Math.round(100*model.fraction), "休息时间进度") : ""}
          <p>看看远处，伸个小懒腰。</p>
        </div>
        <div class="feature-art">
          ${starCloud(true)}
          ${canQuiz ? btn("答题挑战获得观看时间", { style: "strong-blue", icon: "spark",
                action:"start-quiz" })
              : timed ? `<p>${esc(model.restReason)}</p>` : ""}
        </div>
      </section>
    </main>`;
}

function questionTitle(q) {
  const scene = q.scene||[];
  const pictures = scene.length ? `<div class="prompt-pictures" role="img" aria-label="${esc(scene.map(pic=>pic[1]).join("、"))}">${scene.map(([glyph,label,id])=>`<span class="prompt-item" aria-hidden="true">${cardPicture(glyph,label,id)}</span>`).join("")}</div>` : "";
  return `<div class="prompt-block"><h2 class="${q.prompt.length>15?"long":""}">${esc(q.prompt.replace(/。$/,"")+(q.stars?"　"+"⭐".repeat(q.stars):""))}</h2>${pictures}</div>`;
}

function quizPage() {
  const question = model.question;
  const answered = model.quizPicked !== null;
  const corrected = question.correct === model.quizPicked;
  const feedback = answered ? note((corrected ? "答对啦！" : "一起看答案。")+question.explain, corrected ? "success" : "warm", corrected ? "check" : "info") : "";
  return topBar(btn("返回休息",{icon:"back",sheet:"quitChallenge"}))+`<main class="quiz-screen">
    <section class="surface challenge">
      <div class="quiz-top"><h1>${glyph("spark")}答题挑战</h1>
        <div class="question-index"><div class="progress-dots" aria-hidden="true">${Array.from({length:model.count},(_,i)=>`<i class="${model.quizIndex===i?"active":model.quizIndex>i?"done":""}"></i>`).join("")}</div>
        <strong>第 ${model.quizIndex+1} / ${model.count} 题</strong></div>
      </div>
      <div class="question-title ${question.scene?.length?"has-scene":""}">${question.scene?.length?"":art(false)}
        ${questionTitle(question)}
        ${!model.voiceOn?"":btn("再听一遍",{icon:"speaker",style:"soft",action:"quiz-read"})}
      </div>
      <div class="answer-grid">
        ${question.answers.map(([image,label,id],index)=>{
           const state=answered&&index===question.correct?"correct":answered&&index===model.quizPicked?"incorrect":"";
           return `<button class="answer ${state}" data-action="answer" data-value="${index}" type="button" aria-pressed="${index===model.quizPicked}" ${answered&&!model.voiceOn?"disabled":""}>
              ${model.textualQuiz?`<strong class="number-answer">${esc(image)}</strong>`:cardPicture(image,label,id)+`<strong>${esc(label)}</strong>`}
              ${state?glyph(state==="correct"?"check":"close","answer-state"):""}
           </button>`}).join("")}
      </div>
      <div class="challenge-foot"><div class="answer-feedback" aria-live="polite">${feedback||`<p>${model.textualQuiz?(question.scene?.length?"数一数，点选对应的数字。":"算一算，选出正确的答案。"):"点一下你找到的图片。"}</p>`}</div>
       ${btn(model.quizIndex+1>=model.count?"查看结果":"下一题",{icon:"arrow",style:"primary",action:"next-question",disabled:!answered})}
      </div>
    </section>
  </main>`;
}

function resultPage(page) {
  const passed = page === "result";
  return topBar(btn("家长设置", { icon:"lock", style:"soft", page:"pin" }))
    + `<main class="center-screen rest-screen"><section class="surface feature feature-time">
      <div class="feature-copy">
        <div class="rest-tag">${glyph(passed?"star":"heart")}${passed?"答题奖励":"本次挑战"}</div>
        <h1>${passed ? "挑战成功！" : "挑战完成"} </h1>
        <p>${passed ? (model.returning?"马上回到刚才的应用啦！":"奖励时间将在下次打开应用时使用。") : `这次答对了 ${model.score} 道题。休息结束后再继续。`}</p>
        ${passed ? `<strong class="reward-number">+${esc(model.award)}</strong>` : ""}
      </div>
      <div class="feature-art">${starCloud(!passed)}${btn(passed ? "回到桌面" : "回到休息页", {
        style:"primary", icon:passed ? "home" : "cup", action:"finish-result",
      })}</div>
    </section></main>`;
}

function welcomePage() {
  return topBar() + `<main class="center-screen"><section class="surface feature welcome-feature">
    <div class="feature-copy">
      <h1>欢迎来到<br><span class="welcome-name">HaloKids</span></h1>
      <p>先请家长设置密码，再选择应用和使用时间。</p>
      ${btn(model.configured?"继续家长设置":"设置家长密码", { icon:"lock", style:"primary", page:"pinCreate" })}
      <div class="actions">
        ${model.configured?"":btn("权限引导", { icon:"shield", action:"guide-start", value:"welcome" })}
        ${btn("找回访问权限", { style:"plain", sheet:"recoveryHelp" })}
      </div>
    </div>
    <div class="feature-art welcome-art">${starCloud()}${welcomeArt.map(welcomeSymbol).join("")}</div>
  </section></main>`;
}

function passwordPage(page) {
  const creating = page === "pinCreate";
  const quick = page === "pinQuick", adult=page==="pinAdult";
  const blocked = page === "pinError" || model.waiting;
  const caption = creating ? "保存密码，继续设置" : adult?"验证后切换":quick ? "验证并加时" : "进入家长空间";
  const keyGrid = ["1","2","3","4","5","6","7","8","9","清空","0","删除"];
  const fields = (creating ? ["输入新密码", "再输一次"] : ["输入 6 位密码"]).map((label, index) =>
    `<button class="digit-field" type="button" data-action="pin-field" data-value="${index}"
      aria-pressed="${index === model.pinField}" aria-label="${label}，已输入 ${model.pin[index].length} 位">
      <small>${label}</small><span class="dots" aria-hidden="true">
        ${Array.from({length: 6}, (_, i) => `<span class="${i < model.pin[index].length ? "filled" : ""}"></span>`).join("")}
      </span>
    </button>`).join("");
  return topBar(creating?backButton("welcome"):btn("返回",{icon:"back",action:"lock-now"}))
    + `<main class="center-screen"><section class="surface pin-card" aria-label="家长密码">
      <div class="pin-copy">
        ${gem(adult?"person":"lock",quick?"mint":"sky")}
        <h1>${creating ? "创建家长密码" : adult?"切换家长模式":"家长验证"}</h1>
        <p>${creating ? "设置孩子不知道的 6 位数字。" : adult?"请输入家长密码，下一步确认切换。":quick ? "输入 6 位密码，调整今天的时间。" : "输入密码后进入家长设置。"}</p>
        <div class="pin-fields">${fields}</div>
        ${model.pinMessage ? `<div class="pin-error" role="status">${esc(model.pinMessage)}</div>` : ""}
        <div class="actions">
          ${btn(caption, { icon:"lock", style:"primary", action:"verify", disabled:blocked })}
          ${!creating ? btn("忘记密码？", { style:"plain", sheet:"forgot" }) : ""}
        </div>
      </div>
      <div class="pin-key-area">
        <div class="pin-keys" role="group" aria-label="数字键盘">
          ${keyGrid.map(key => `<button type="button" data-action="pin-key" data-value="${key}" class="key${key.length > 1 ? " edit" : ""}" ${blocked ? "disabled" : ""}>${key}</button>`).join("")}
        </div>
        <p>${creating ? "密码保存在这台平板" : "离开或 3 分钟后自动锁定"}</p>
      </div>
    </section></main>`;
}

function permissionGuide(page) {
  const active = permissions.findIndex(permission => permission.route === page);
  const entry = permissions[active];
  const completed = active < 0;
  const options=model.setupConsent&&!completed?permissions.filter((p,i)=>model.permissionsSelected[i]):permissions;
  const position=options.findIndex(p=>p.route===page);
  const next=options[position+1]?.route??"guideDone";
  const enabled = model.grants.filter(Boolean).length;
  const status = completed ? stateBadge(enabled===5?"全部完成":"可稍后补充",enabled===5?"success":"warn",enabled===5?"check":"info")
    : stateBadge(model.grants[active] ? "已开启" : "待授权", model.grants[active] ? "success" : "warn");
  return topBar(backButton(guideExit))
    + `<main class="guide-screen"><section class="surface guide-card">
      <nav class="guide-list" style="--choices:${options.length}" aria-label="授权步骤">
        ${completed?`<div class="guide-result">${art(false)}<strong>${enabled} / 5</strong><p>已开启的权限</p></div>`:options.map((item, i) => `<button class="nav-button" type="button" data-page="${item.route}" aria-label="${item.title}" ${i === position ? 'aria-current="page"' : ""}>
          ${chip(item.icon,item.tone)}<span>${item.title}</span>${model.grants[permissions.indexOf(item)]?glyph("check","complete-mark"):""}
        </button>`).join("")}
      </nav>
      <div class="guide-copy">
        <div class="guide-topline"><small>权限引导${completed ? "" : ` · ${position+1} / ${options.length}`}</small>${status}</div>
        ${completed ? "" : gem(entry.icon,entry.tone)}
        <h1>${completed ? "权限检查结果" : entry.title}</h1>
        ${completed ? `<div class="guide-summary rows">${permissions.map((p,i) =>
          row(p.title,{ value:model.grants[i] ? "已开启" : "待授权", icon:p.icon, tone:p.tone, page:p.route })).join("")}</div>
          ${note(model.grants[4] ? "可在「桌面与恢复 → 儿童守护」另开防跳过与防误卸载。" : "权限可稍后补充。防跳过与防误卸载在「桌面与恢复 → 儿童守护」单独开启。")}`
         : `<p>${entry.detail}</p>
           ${active === 1 ? note(model.homeHealth==="mismatch"?"系统入口不一致。请先选原桌面，再选 HaloKids。":"系统列表没有 HaloKids 时，可以继续从应用图标进入。")
               : note(["跳过后，可能无法从其他应用收到休息通知。","","跳过后，从其他桌面返回需要手动操作。","跳过后，无法确认当前应用是否仍在前台。","跳过后，可能要回到儿童首页才能看到休息页。"][active])}`}
        <div class="actions">
          ${completed ? btn("完成", { style:"primary", icon:"check", page:guideExit })
          : (model.grants[active] ? btn("继续", { style:"primary", page:next, icon:"arrow" })
            : btn(active===1&&model.homeHealth==="mismatch"?"重新选择桌面":entry.action, { style:"primary", action:"request-permission", value:active, icon:"external" }))
          + (model.grants[active]?"":btn("暂不授权", { page:next }))
          + (active === 1 ? btn("没有选择框", { style:"plain", sheet:"roleUnavailable" }) : "")
          + (active === 4 ? btn("预览休息页", { style:"plain", sheet:"restPreview", icon:"eye" }) : "")}
        </div>
        ${!completed ? btn(model.configured?"结束引导":"稍后设置", { style:"plain small", page:guideExit }) : ""}
      </div>
    </section></main>`;
}

const guardianDescriptions={
 parent:"查看今天的使用额度和儿童桌面设置。",system:"核对实际生效的权限，管理桌面和恢复码。",apps:"只在应用小屋中显示家长选中的应用。",time:"安排孩子每天可以使用平板的时间。",quizRules:"每个年龄段 1,000 题，可先试做。",voice:"选择播报场景，调整平板媒体音量即可改变音量。",author:"感谢你支持 HaloKids 的独立开发。",feedback:"获取新版本，或向开发者反馈问题。"
};

function assignmentText(group) {
  return group === "none" ? "未加入小屋" : "已加入「" + groupInfo[group][0] + "」";
}
function assignmentCount() {
  return apps.length+" 个 · 已允许 "+model.assignments.filter(x=>x!=="none").length+" 个";
}
function assignmentContent() {
  const index = model.selectedApp;
  return `<div class="inline selected-app">${iconTile(index,true)}<div><h3>${esc(apps[index][0])}</h3>
      <p>${assignmentText(model.assignments[index])}</p></div></div>
    <div class="choice-list" role="radiogroup" aria-label="分配应用分组">
      ${Object.entries(groupInfo).map(([group,[label,icon,tone]]) => choice(label,{
        icon,tone, selected: model.assignments[index] === group, value:group,action:"assign-group",
      })).join("")}
    </div>`;
}

function appsSettings() {
  if (!apps.length && model.scanning) return panel("正在读取平板应用",note("正在为应用整理图标和分组。"));
  if (!apps.length) return panel("", `<div class="empty-state">${gem("folder")}<h2>没有读取到可启动应用</h2>
    <p>返回应用列表后，可以重新读取平板上的应用。</p>${btn("重新读取",{ icon:"rotate", action:"rescan", style:"soft" })}</div>`);
  return `<div class="apps-admin">
    <section class="surface apps-browser">
      <header class="panel-head"><h2>平板应用</h2><small>${assignmentCount()}</small></header>
      <label class="search-control">${glyph("search")}<input type="search" id="app-query" placeholder="搜索平板上的应用" autocomplete="off" aria-label="搜索平板上的应用" value="${esc(model.filter||"")}"></label>
      <div class="apps-list scroll" tabindex="0" aria-label="平板应用列表">
        ${apps.map(([label], index) => `
          <button class="app-row" type="button" data-action="selected-app" data-value="${index}" aria-pressed="${index === model.selectedApp}">
            ${iconTile(index,true)}<span class="app-name"><strong>${esc(label)}</strong><small>${groupInfo[model.assignments[index]][0]}</small></span>
            ${glyph("next","chevron")}
          </button>`).join("")}
        <p class="no-results">没有找到应用，试试其他关键词。</p>
      </div>
    </section>
    <section class="surface assignment assignment-desktop">
      <header class="panel-head"><h2>分组设定</h2></header>${assignmentContent()}<p class="assign-note">更改自动保存。新安装的应用默认不加入小屋。</p></section>
  </div>`;
}

function subjectTitle(value){
  return model.age==="1–3 岁"?({"数与运算":"看图数数","找规律":"形状和颜色"})[value]||value:value;
}
function quizSettings() {
  if(!model.quizEnabled)return banner(gem("spark","peach"),"已关闭答题加时","到点后直接休息，试做不会开启加时。",btn("试做题目",{action:"sample",icon:"eye"})+btn("重新开启",{action:"toggle",value:"quizEnabled",style:"soft"}));
  return `<section class="surface panel" style="padding-block:5px">${row("允许答题加时",{
    icon:"spark", tone:"peach", checked:model.quizEnabled, action:"toggle", parameter:"quizEnabled",
    detail:"休息时答题，达标后获得观看时间。",
  })}</section>
  <div class="split-cards">
    ${panel("题目", stack([
      row("年龄 / 难度",{ icon:"person", value:model.age, sheet:"age" }),
      row("科目",{ icon:"book", tone:"sky", value:subjectTitle(model.subject), sheet:"subject" }),
      row("每轮题量",{ icon:"grid", value:`${model.count} 道`, sheet:"count" }),
      row("达标标准",{ icon:"check", tone:"mint", value:`至少答对 ${model.target} 道`, sheet:"target" }),
    ]))}
    ${panel("奖励", stack([
      row("每轮加时",{ icon:"plus", tone:"peach", value:`${model.bonus} 分钟`, sheet:"bonus" }),
      row("每天奖励次数",{ icon:"calendar", tone:"sky", value:`最多 ${model.awards} 次`, sheet:"awards" }),
    ]),{ extra:`<div class="stack" style="margin-top:8px">${note(`答对 ${model.target} / ${model.count} 道，奖励 ${model.bonus} 分钟。`,"warm","star")}
      <div class="practice-actions">${btn("试做题目",{icon:"eye",action:"sample",style:"soft"})+btn("答题规则",{icon:"info",sheet:"quizHelp",style:"small"})}</div></div>` })}
  </div>`;
}

function voiceSettings() {
  return `<div class="split-cards">
    ${panel("播报场景",stack(voiceOptions.map(([title, detail, icon], i) => row(title,{
      detail, icon, checked:model.voice[i], tone:i % 2 ? "sky" : "lilac", action:"voice-toggle", parameter:i,
    }))))}
    <section class="surface panel voice-art">
      <div class="speaking-star">${art(false)}</div>
      <div><h2>试听语音</h2><p>音量跟随平板的媒体音量。</p></div>
      <div class="wave" aria-hidden="true">${[4,8,10,7,13,22,16,28,32,22,44,53,26,37,17,31,22,12,29,34,18,12,9,5,4].map(height => `<span style="--bar:${height}px"></span>`).join("")}</div>
      <div class="actions">${btn("试听一段",{ icon:"play", style:"primary", action:"listen", value:"voicePreview" })+btn("听不到声音？",{style:"plain",sheet:"voiceBlocked"})}</div>
    </section>
  </div>`;
}

function qrCard(label, key) {
  return `<section class="surface panel qr-card"><h2>${label}</h2>
    <button type="button" class="qr-button" data-open="${key}" aria-label="放大${label}"><img alt="${label}" src="${assets[key]}"></button>
    ${btn("放大二维码",{ icon:"eye",style:"small",sheet:key })}
  </section>`;
}

function authorSettings() {
  return `<div class="split-cards">${qrCard("微信收款码","payWeChat")}${qrCard("支付宝收款码","payAlipay")}</div>
  <section class="surface panel contact-line">
    <div class="inline">${chip("mail","peach")}<div><h2>联系作者</h2><p>微信、抖音、小红书和邮箱</p></div></div>
    ${btn("联系作者",{ icon:"mail", style:"soft", sheet:"contacts" })}
  </section>`;
}

function updateSettings() {
  const failed=model.updateFailed===true;
  const offered = !!model.nextVersion;
  const status = failed?"本次更新未完成":model.update === "checking" ? "正在检查更新…" :
    model.update === "downloading" ? "正在下载并校验 APK…" :
    model.update === "downloaded" ? "安装包已校验" :
    model.update === "current" ? "当前已是最新版本" : (model.status||"当前版本 "+model.version);
  return `<div class="split-cards">
    ${panel("软件更新",`<div class="stack">
      <div class="app-mark"><img src="${assets.mark}" alt=""><span>HaloKids</span></div>
      ${failed?note(model.status,"warm"):""}
      ${stateBadge(status, model.update === "downloaded" || model.update === "current" ? "success" : "neutral",
         model.update === "downloaded" ? "check" : "download")}
      ${offered ? `<div><h3>发现新版 v${esc(model.nextVersion)}</h3><p>更新将核对应用版本与发布签名。</p></div>
        <div class="actions">${btn(model.update === "downloaded" ? "安装更新" : "下载更新",{
          action:model.update === "downloaded" ? "install-update" : "download-update", style:"primary", icon:"download", disabled:["checking","downloading"].includes(model.update),
        })}${btn("更新说明",{ sheet:"releaseNotes" })}${btn("检查更新",{action:"check-update",disabled:["checking","downloading"].includes(model.update)})}</div>`
        : btn(failed?"重新检查":"检查更新",{ action:"check-update", style:"primary", icon:"rotate", disabled:["checking","downloading"].includes(model.update) })}
      </div>`,{ icon:"download",tone:"sky" })}
    ${panel("问题反馈",`<div class="stack"><p>复制诊断信息，再到 GitHub 描述遇到的问题。</p>
      ${stack([
        row("复制诊断信息",{icon:"copy",sheet:"diagnostics"}),
        row("前往 GitHub 反馈",{icon:"external",tone:"sky",sheet:"githubFeedback"}),
      ])}</div>`,{icon:"info",tone:"lilac"})}
  </div>`;
}

function errorPage() {
  return topBar(btn("系统桌面设置",{action:"systemHome"})) + `<main class="center-screen"><section class="surface feature">
    <div class="feature-copy">${gem("info","peach")}
      <h1>暂时无法读取设置</h1><p>请重新打开 HaloKids，或查看家长恢复步骤。</p>
      <div class="actions">${btn("重试",{ style:"primary",icon:"rotate", action:"retry" })}
        ${btn("查看恢复步骤",{ sheet:"recoveryHelp" })}</div>
    </div><div class="feature-art">${starCloud(true)}</div>
  </section></main>`;
}
