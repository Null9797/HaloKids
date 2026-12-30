"use strict";
// Android sends a scoped snapshot through the port. There is no local authority or saved password here.
let channel, activeW=0, activeH=0, pinSent=false;
let lastKeyboard=0, pendingVersion="";
function send(op,value="",extra={}){
 if(channel) channel.postMessage(JSON.stringify({op,value,token:model.token,...extra}));
}
function duration(s){return bigDuration(Math.floor(s/60),s%60)}
function realIcon(i,tiny){
 if(!apps[i])return "";
 return `<span class="app-glyph real${tiny?" tiny":""}" aria-hidden="true"><img alt="" src="icon/${esc(apps[i][1])}" loading="lazy" decoding="async" draggable="false"></span>`;
}
function cardPicture(image,word,id){
 if(["火车","飞机","自行车","西瓜","葡萄","香蕉","小狗","小猫","小兔"].includes(word))return questionArt(word);
 const colors={red:"#ec454c",yellow:"#ffca22",blue:"#297dec",green:"#17ae65",purple:"#8b54d7",circle:"#399af5",square:"#ef842d",triangle:"#7354eb",heart:"#f46277"};
 if(Object.prototype.hasOwnProperty.call(colors,id)){
   const shape=id==="triangle"?'<path d="M50 9 95 88H5Z"/>':
     id==="heart"?'<path d="M50 91 12 54C-13 21 26 -4 50 23 74 -4 113 21 88 54Z"/>':
     id==="square"?'<rect x="10" y="10" width="80" height="80" rx="4"/>':'<circle cx="50" cy="50" r="42"/>';
   return `<svg class="picture-drawing shape" viewBox="0 0 100 100" fill="${colors[id]}" aria-hidden="true">${shape}</svg>`;
 }
 return `<span aria-hidden="true" class="picture-symbol">${esc(image)}</span>`;
}
function emptyLibrary(){
 const error=model.scanFailed, scan=model.scanning;
 return `<div class="empty-state">${gem(error?"rotate":"folder","sky")}<h2>${scan?"正在整理应用…":error?"暂时没找到应用":"小屋等你来布置"}</h2><p>${scan?"正在读取平板上的应用。":error?"请重新读取平板上的应用。":"请家长在「应用与分组」里添加应用。"}</p>${scan?"":error||model.isAdult?btn("重新读取",{action:"rescan"}):btn("家长设置",{page:"pin",icon:"lock",style:"soft"})}</div>`;
}
function fit(){
 const w=window.innerWidth,h=window.innerHeight;
 if(w<=0||h<=0)return;
 const keyboard=activeW===w && (h<activeH*.78 || lastKeyboard&&h<activeH*.9) && (document.activeElement?.tagName==="INPUT"||lastKeyboard);
 if(!keyboard){activeW=w;activeH=h;}
 const portrait=activeH>activeW;
 const compact=portrait?activeW<838||activeH<1120:activeW<1180||activeH<713;
 const height=portrait?(compact?948:1140):(compact?603:752);
 const width=portrait?(compact?720:900):(compact?1024:1280);
 let scale=Math.min(activeW/width,activeH/height);
 if(Math.abs(scale-1)<.052 && (portrait||activeW>=1000))scale=1;
 const dw=activeW/scale,dh=activeH/scale;
 const font=Math.min(1.17,Math.max(1,model.font||1));
 lastKeyboard=keyboard?Math.max(0,(activeH-h)/scale):0;
 self.classList.toggle("ime",!!lastKeyboard);
 self.classList.toggle("compact",compact);
 self.classList.toggle("portrait",portrait);
 self.classList.toggle("type-large",font>=1.1);
 for(const [name,v] of Object.entries({dw:dw+"px",dh:dh+"px",zoom:scale,scale:font,keyboard:lastKeyboard+"px"}))self.style.setProperty("--"+name,v);
 if(lastKeyboard)requestAnimationFrame(()=>document.activeElement?.scrollIntoView({block:"nearest"}));
}
function hideKeys(){
 if(document.activeElement?.tagName==="INPUT"||lastKeyboard){
  document.activeElement?.blur();send("hideInput");
 }
}
function closeSheet(){
 if(!opened)return;
 if(opened==="updateNotice")pendingVersion="";
 if(opened==="recoveryNew")send("dropCode");
 if(opened==="sample")send("sampleEnd");
 hideKeys();
 opened=null;modalData={};renderOverlay(false);
 if(origin?.isConnected)origin.focus({preventScroll:true});
 origin=null;
}
function openSheet(id,details={}){
 if(id==="homePicker"){closeSheet();send("homeSettings");return}
 if(id==="recoveryNew"&&!details.code){send("newCode");return}
 if(!sheets[id])return;
 hideKeys();
 if(!opened)origin=document.activeElement;
 opened=id;modalData=details;renderOverlay(true)
}
function draw(keep=false,keepRail=false){
 const scrolls=keep?[...app.querySelectorAll(".scroll")].map(n=>n.scrollTop):[];
 const gate=current.startsWith("rest")||current==="quiz"||current.startsWith("result");
 self.dataset.route=current;
 self.classList.toggle("guardian-mood",isGuardian(current));
 self.classList.toggle("adult-mood",current==="adult"||current==="adultConfirm");
 self.classList.toggle("parent-mood",isGuardian(current)||current.startsWith("pin")||current==="add");
 self.classList.toggle("rest-mood",gate);
 if(keepRail && app.querySelector(".guardian-rail"))guardianPage(current,true);
 else app.innerHTML=screenContent(current);
 if(keep && scrolls.some(Boolean))app.querySelectorAll(".scroll").forEach((n,i)=>{if(scrolls[i])n.scrollTop=scrolls[i]});
 const head=app.querySelector(".question-title h2");
 if(head && head.textContent.length>15)head.classList.add("long");
 if(model.dailySeconds%60)app.querySelector(".daily-value")?.classList.add("precise");
 if(model.remaining>=1000)app.querySelector(".daily-value")?.classList.add("wide");
 if((current==="apps"&&model.filter) || (current==="adult"&&model.search))markSearch();
 if(!opened || opened==="assign")renderOverlay(false);
}
function eventMessage(e){
 const v=e.value;
 switch(e.event){
 case "sample":
    if(current==="quizRules"&&(!opened||opened==="sample")){
        openSheet("sample",JSON.parse(v));
    }
    break;
 case "shelf":switchShelf(v);break;
 case "assignment":updateAssignment(v);break;
 case "previewVoice":showPreview(v);break;
 case "budget":{
    const text=app.querySelector(".clock-text h2");
    if(text && ["home","paused"].includes(current)){
      const seconds=Math.max(0,Number(v)),display=duration(seconds);
      if(seconds===model.seconds)break;
      const ratio=Math.min(1,model.fraction*seconds/Math.max(1,model.seconds));
      model.seconds=seconds;
      model.fraction=ratio;
      text.textContent=display;
      text.classList.toggle("long",display.length>6);
      text.setAttribute("aria-label","本段可用 "+display);
      setArc(ratio);
    }
    break;
 }
 case "tick":{
    const text=app.querySelector(".rest-time:not(.long)");
    if(text && current!=="restDaily"){
        const bar=app.querySelector(".meter>span");
        if(bar){
            const percent=Math.min(100,model.fraction*Math.max(0,Number(v))/Math.max(1,model.seconds)*100);
            bar.style.width=percent+"%";
            bar.parentNode.setAttribute("aria-valuenow",String(Math.round(percent)));
        }
        text.textContent=duration(Number(v))
    }
    break;
 }
 case "back":back();break;
 case "recovery":openSheet("recoveryNew",{code:v});break;
 case "error":clearRail();endLaunch();if(overlay.querySelector("#form-message"))reportError(v);else announce(v);pinSent=false;break;
 case "saved":closeSheet();announce("已保存");break;
 case "toast":announce(v);break;
 case "reset":closeSheet();model.pin=["",""];pinSent=false;draw();break;
 case "sheet":endLaunch();openSheet(v);break;
 case "updateNotice":pendingVersion=v;if(!opened&&["home","paused"].includes(current))openSheet("updateNotice");break;
 case "redact":panelCache.clear();clearInteraction();clearTimeout(toastTimer);toast.textContent="";toast.classList.remove("visible");pendingVersion="";model={};pinSent=false;apps=[];current="";opened=null;modalData={};origin=null;overlay.replaceChildren();app.replaceChildren();app.inert=false;break;
 }
}
// Returning from an app changes the budget and often the session gate, but
// the catalog usually stays identical. Never preserve tiles across a new token
// assignment, a mode change or a visibility revocation.
function sameShelf(before,s){
 const home=p=>p==="home"||p==="paused";
 return home(current)&&home(s.page)&&!opened&&!s.open&&!s.isAdult&&!before.isAdult&&
   s.group===before.group && s.date===before.date && s.greeting===before.greeting&&
   s.scanning===before.scanning&&s.scanFailed===before.scanFailed&&
   !!s.items && s.items.length===apps.length && apps.every((a,i)=>
     a[1]===s.items[i][1] && a[0]===s.items[i][0] && a[2]===s.items[i][2]) &&
   !!app.querySelector(".clock-card .time-arc");
}
function updateClock(){
 const dial=app.querySelector(".clock-card");
 const paused=current==="paused", label=duration(model.seconds);
 self.dataset.route=current;
 const clock=dial.querySelector(".clock-text h2");
 clock.textContent=label;
 clock.classList.toggle("long",label.length>6);
 clock.setAttribute("aria-label","本段可用 "+label);
 dial.querySelector(".clock-kind").innerHTML=glyph(paused?"pause":"timer")+"本段可用";
 setArc(model.fraction);
 const daily=dial.querySelector(".daily-value");
 daily.innerHTML=dailyBalance();
 daily.classList.toggle("precise",!!(model.dailySeconds%60));
 daily.classList.toggle("wide",model.remaining>=1000);
 const meter=dial.querySelector(".time-balance .meter"),percent=Math.round(100*model.dayFraction);
 meter.setAttribute("aria-valuenow",String(percent));
 meter.querySelector("span").style.width=percent+"%";
 dial.querySelector(".time-balance p").textContent=paused?"已暂停 · 打开应用继续":model.quizWon?"挑战奖励 · 打开应用开始计时":"打开应用后开始计时";
 endLaunch();
}
function setArc(ratio){
 const a=(135+270*ratio)*Math.PI/180;
 app.querySelector(".arc-remaining").setAttribute("stroke-dasharray",(270*ratio)+" 360");
 const dot=app.querySelector(".arc-end");
 dot.setAttribute("cx",160+144*Math.cos(a));
 dot.setAttribute("cy",160+144*Math.sin(a));
}
function receive(s){
 if(s.event)return eventMessage(s);
 const changed=s.page!==current||model.token!==s.token;
 const before=model;
 const keepShelf=sameShelf(before,s);
 self.classList.toggle("light-effects",!!s.lightEffects);
 if(!isGuardian(s.page))panelCache.clear();
 // A later rail tap may arrive while Kotlin is changing the navigation token.
 // Replay only that tap, and only after the expected authenticated response.
 const follow=changed && waitingRail && waitingRail.page===s.page && waitingRail.token===before.token ? queuedRail : "";
 const keepRail=isGuardian(current)&&isGuardian(s.page)&&before.isAdult===s.isAdult&&before.firstSetup===s.firstSetup;
 if(changed)clearInteraction();
 if(changed){
  opened=null;modalData={};origin=null;
  if(!s.waiting)pinSent=false;
 }
 const sameList=!changed && !!s.items;
 const selected=sameList?apps[model.selectedApp]?.[1]:null;
 apps=s.items||[];
 const index=selected?apps.findIndex(a=>a[1]===selected):0;
 model={...s,assignments:apps.map(a=>a[2]),selectedApp:Math.max(0,index),
  filter:sameList?before.filter||"":"",search:sameList?before.search||"":"",
  permissionsSelected:!changed&&before.permissionsSelected?before.permissionsSelected:permissions.map((p,i)=>s.page==="permissionPlan"?i<=1:!!(s.guideMask&(1<<i))),
  setupConsent:s.page.startsWith("guide"),pin:!changed && !s.pinMessage?before.pin||["",""]:["",""],pinField:!changed&&!s.pinMessage?before.pinField||0:0};
 if(opened==="assign"&&index<0)closeSheet();
 if(!s.waiting)pinSent=false;
 current=s.page;
 guideExit=s.configured?"system":"welcome";
 if(before.font!==model.font || activeW!==innerWidth || activeH!==innerHeight)fit();
 // Preserve the actual switch nodes so the thumb can travel to its new state.
 if(keepShelf)updateClock();
 else if(!changed && current==="voice" && !s.open && app.querySelector(".voice-art")){
    app.querySelectorAll('[data-action="voice-toggle"]').forEach(b=>{
      b.setAttribute("aria-checked",String(!!model.voice[+b.dataset.value]));
    });
 }else draw(!changed && before.group===model.group,keepRail);
 if(s.open)openSheet(s.open);
 if(s.page==="feedback"&&s.updateFailed&&s.status&&/校验失败|签名不符|签名不匹配/.test(s.status)&&!opened)openSheet("lostDownload");
 if(pendingVersion&&!opened&&(current==="home"||current==="paused"))openSheet("updateNotice");
 if(follow&&!opened&&isGuardian(current))chooseRail(follow);
}
function keyPress(v){
 if(pinSent||current==="pinError"||model.waiting)return;
 const k=model.pinField;
 let p=model.pin[k];
 if(v==="删除")p=p.slice(0,-1);
 else if(v==="清空")p="";
 else if(/^[0-9]$/.test(v)&&p.length<6)p+=v;
 model.pin[k]=p;
 if(current==="pinCreate"&&k===0&&p.length===6)model.pinField=1;
 if(model.pinMessage){model.pinMessage="";draw();}else{
  app.querySelectorAll(".digit-field").forEach((f,i)=>{
    f.setAttribute("aria-pressed",String(i===model.pinField));
    f.setAttribute("aria-label",(current==="pinCreate"?i?"再输一次":"输入新密码":"输入 6 位密码")+"，已输入 "+model.pin[i].length+" 位");
    f.querySelectorAll(".dots span").forEach((dot,j)=>dot.classList.toggle("filled",j<model.pin[i].length))
  })
 }
 if(current!=="pinCreate" && p.length===6)verify()
}
function verify(){
 if(pinSent||model.waiting)return;
 const [a,b]=model.pin;
 if(!/^\d{6}$/.test(a)){model.pinMessage="请输入 6 位数字。";model.pinField=0;draw();return}
 if(current==="pinCreate"&&a!==b){model.pinMessage="两次密码不一致，请再输入一次。";model.pin[1]="";model.pinField=1;draw();return}
 pinSent=true;send("pin",a);model.pin=["",""];
}
function back(){
 clearRail();
 if(opened){closeSheet();return}
 if(current==="quiz"){openSheet("quitChallenge");return}
 if(current.startsWith("result")){send("finishResult",model.receipt);return}
 if(current.startsWith("guide")){send("finishGuide");return}
 if(current==="adultConfirm"||current==="add"||current.startsWith("pin")){send("exit");return}
 if(current==="advancedResult"){send("page","advanced");return}
 if(healthRoutes.includes(current)){send("page","system");return}
 if(current==="parent"&&model.firstSetup){openSheet("firstHandoff");return}
 if(current==="rest"||current==="restOff"||current==="restDaily"||current==="restClosed")return;
 send("back")
}
let waitingRail=null,queuedRail="",railTimeout=0;
function clearRail(){
 clearTimeout(railTimeout);
 app.querySelector(".nav-button[aria-busy]")?.removeAttribute("aria-busy");
 waitingRail=null;queuedRail="";
}
function chooseRail(page){
 if(!isGuardian(current)||!parentNav.includes(page))return;
 if(!waitingRail&&current===page)return;
 app.querySelector(".nav-button[aria-busy]")?.removeAttribute("aria-busy");
 app.querySelector(`.nav-button[data-page="${page}"]`)?.setAttribute("aria-busy","true");
 if(waitingRail){queuedRail=page;return}
 waitingRail={page,token:model.token};
 railTimeout=setTimeout(clearRail,1600);
 go(page);
}
function go(page){
 hideKeys();
 if(page===current && opened){closeSheet();return}
 if(current.startsWith("guide")&&(page==="system"||page==="welcome")){send("finishGuide");return}
 if(page.startsWith("guide")){
    const slot=permissions.findIndex(p=>p.route===page);
    // A skipped permission can be opened directly from the full results list.
    const selected=current==="guideDone"&&slot>=0?1<<slot:mask();
    send("step",page,{mask:selected});return
 }
 if(current==="adultConfirm"&&page==="adult"){send("enterAdult");return}
 if(page==="adult"){if(current==="adult"){model.search="";app.querySelector("#adult-query").value="";markSearch()}else send("closeSettings");return}
 if(page==="adultConfirm"){send("askAdult");return}
 if(page.startsWith("pin")){send("parent",page==="pinAdult"?"mode":page==="pinQuick"?"quick":"");return}
 if(page==="welcome"){send("exit");return}
 if(page==="parent"&&current==="adult"){send("parent");return}
 if(current==="welcome")return;
 send("page",page)
}
// Scope cached grids to one mounted shelf. Redaction or a new catalog drops the entire cache.
const shelfCache=new WeakMap();
function switchShelf(id){
 if(!["home","paused"].includes(current)||!["learn","story","play"].includes(id)||id===model.group)return;
 const host=app.querySelector(".shelf-scroll"),bar=app.querySelector(".segments");
 if(!host||!bar)return;
 let grids=shelfCache.get(host);
 if(!grids){
   grids=new Map([[model.group,host.firstElementChild]]);
   shelfCache.set(host,grids);
 }
 grids.get(model.group).hidden=true;
 model.group=id;
 const items=shelfItems();
 bar.dataset.group=id;
 for(const node of bar.querySelectorAll(".segment"))node.setAttribute("aria-pressed",String(node.dataset.value===id));
 app.querySelector(".shelf-head small").innerHTML=shelfCount(items.length);
 const grid=grids.get(id);
 if(grid)grid.hidden=false;
 else{
   host.insertAdjacentHTML("beforeend",shelfContent(items));
   grids.set(id,host.lastElementChild);
 }
 host.scrollTop=0;
}
function updateAssignment(value){
 if(current!=="apps")return;
 const [key,group]=value.split(":");
 const index=apps.findIndex(item=>item[1]===key);
 if(index<0||!Object.prototype.hasOwnProperty.call(groupInfo,group))return;
 model.assignments[index]=group;
 apps[index][2]=group;
 const row=app.querySelector(`.app-row[data-value="${index}"] .app-name small`);
 if(row)row.textContent=groupInfo[group][0];
 const count=app.querySelector(".apps-browser .panel-head small");
 if(count)count.textContent=assignmentCount();
 if(model.selectedApp!==index)return;
 // Also refresh the hidden large-screen panel in case the tablet rotates with a sheet open.
 for(const where of [app,overlay]){
   const caption=where.querySelector(".selected-app p");
   if(caption)caption.textContent=assignmentText(group);
   for(const choice of where.querySelectorAll('[data-action="assign-group"]')){
     choice.setAttribute("aria-checked",String(choice.dataset.value===group));
   }
 }
}
function showPreview(state){
 if(current!=="voice")return;
 const playing=state==="playing";
 const wave=app.querySelector(".voice-art .wave"), label=app.querySelector('[data-action="listen"] span');
 wave?.classList.toggle("sounding",playing);
 if(label)label.textContent=playing?"正在试听":"试听一段";
 if(state==="failed")announce("暂时无法播放，请再试一次。");
}
let searchFrame=0;
function markSearch(){
 const adult=current==="adult";
 if(!adult&&current!=="apps")return;
 const holder=app.querySelector(adult?".all-apps":".apps-list");if(!holder||!apps.length)return;
 const query=(adult?model.search:model.filter).trim().toLowerCase();
 const rows=holder.querySelectorAll(adult?".app-tile":".app-row");
 let matches=0,first=null;
 for(const node of rows){
   const name=apps[+node.dataset.value][0];
   const visible=!query||name.toLowerCase().includes(query);
   if(node.hidden===visible)node.hidden=!visible;
   if(visible){matches++;if(!first)first=node}
 }
 holder.classList.toggle("no-match",matches===0);
 if(adult)return;
 const previous=holder.querySelector('[aria-pressed="true"]');
 const box=app.querySelector(".assignment-desktop");
 if(box){
   box.inert=!matches;
   box.classList.toggle("filtered-out",!matches);
 }
 if(first&&(!previous||previous.hidden))selectApp(first);
}
function selectApp(target){
 const previous=app.querySelector('.app-row[aria-pressed="true"]');
 if(previous===target)return;
 previous?.setAttribute("aria-pressed","false");
 target.setAttribute("aria-pressed","true");
 model.selectedApp=+target.dataset.value;
 const box=app.querySelector(".assignment-desktop");
 if(box)box.innerHTML=`<header class="panel-head"><h2>分组设定</h2></header>${assignmentContent()}<p class="assign-note">更改自动保存。新安装的应用默认不加入小屋。</p>`;
}

function mask(){return model.permissionsSelected.reduce((n,b,i)=>n|(b?1<<i:0),0)}
function quizAction(op,v){send(op,v,{index:model.quizIndex,challenge:model.challenge})}
function setNumeric(v){
 const input=overlay.querySelector("#numeric-value");
 if(!input)return;
 input.value=String(Math.max(1,Math.min(limitsFor(opened),Number(v)||1)));
 input.dispatchEvent(new Event("input",{bubbles:true}))
}
function saveNumber(){
 const input=overlay.querySelector("#numeric-value");
 const n=Number(input.value),max=limitsFor(opened);
 if(!Number.isInteger(n)||n<1||n>max){reportError("请输入 1 到 "+max+" 的整数。",input.id);return}
 send(numeric[opened].credit?"credit":"rule",n,{key:opened});
}
function saveTime(){
 const h=document.getElementById("schedule-hour"),m=document.getElementById("schedule-minute");
 if(!h.value||!m.value||!h.checkValidity()||!m.checkValidity()){reportError("请输入有效的小时和分钟。",h.id);return}
 const v=digit(+h.value)+":"+digit(+m.value);
 if(model[opened==="to"?"from":"to"]===v){reportError("开始时间和结束时间不能相同。",h.id);return}
 send("rule",v,{key:opened})
}

sheets.updateNotice=information("发现新版 HaloKids","download",()=>sheetBody("v"+pendingVersion+" 已发布。请家长验证密码后查看更新说明和下载。"),()=>cancel("稍后")+ok("前往家长设置","parent-update",null,"lock"));
sheets.releaseNotes=information("更新说明","download",()=>sheetBody(model.notes||"本次发布未附更新说明。"));
function action(k,v,target){
 switch(k){
 case "pin-field":
   model.pinField=Number(v);
   app.querySelectorAll(".digit-field").forEach((f,i)=>f.setAttribute("aria-pressed",String(i===model.pinField)));
   break;
 case "pin-key":keyPress(v);break;
 case "verify":verify();break;
 case "lock-now":
   if(current==="adult"||isGuardian(current))send("child");else send("exit");break;
 case "finish-setup":if(opened==="firstHandoff")send("child");else openSheet("firstHandoff");break;
 case "go-add":send("page","add");break;
 // A tap back to the displayed group can arrive before the preceding native reply.
 case "group":send("group",v);break;
 case "open-adult-app":case "launch-app":
    if(!apps[+v] || !beginLaunch(target))break;
    hideKeys();send("launch",apps[+v][1]);break;
 case "homeSettings":case "developer":closeSheet();send(k);break;
 case "rescan":case "systemHome":case "retry":send(k);break;
 case "selected-app":{
    hideKeys();
    selectApp(target);
    const box=app.querySelector(".assignment-desktop");
    if(!box||self.matches(".compact.portrait"))openSheet("assign");
    break
 }
 case "assign-group":
    if(searchFrame){cancelAnimationFrame(searchFrame);searchFrame=0;markSearch();break}
    if(app.querySelector(".apps-list.no-match"))break;
    send("assign",v,{item:apps[model.selectedApp][1]});break;
 case "toggle":send("rule",String(!model[v]),{key:v});break;
 case "choose":send("rule",v,{key:opened});break;
 case "amount":setNumeric(v);break;
 case "step-entry":setNumeric(Number(document.querySelector("#numeric-value").value)+Number(v));break;
 case "save-number":saveNumber();break;
 case "time-preset":{const a=v.split(":");document.getElementById("schedule-hour").value=a[0];document.getElementById("schedule-minute").value=a[1];break}
 case "save-time":saveTime();break;
 case "voice-toggle":send("voice",+v);break;
 case "listen":case "retry-listen":closeSheet();send("listen");break;
 case "sample":send("sample");break;
 case "sample-answer":{
   if(opened!=="sample")return;
   const idx=Number(v),q=modalData.question;
   if(modalData.voiceOn)send("sampleSound",v,{sampleId:modalData.challenge});
   overlay.querySelectorAll(".answer").forEach((b,i)=>{
     b.classList.toggle("correct",i===q.correct);
     b.classList.toggle("incorrect",i===idx && idx!==q.correct);
     b.setAttribute("aria-pressed",String(i===idx));
   });
   const label=q.answers[q.correct][1];
   const lead=idx===q.correct?"答对啦！":q.explain.startsWith("答案是")?"再看一看，":"正确答案是"+label+"。";
   overlay.querySelector(".sample-feedback").textContent=lead+q.explain;
   break
 }
 case "sample-read":
   if(opened==="sample"&&modalData.voiceOn)send("sampleSound","prompt",{sampleId:modalData.challenge});
   break;
 case "start-quiz":send("startQuiz",model.restEnd);break;
 case "finish-result":send("finishResult",model.receipt);break;
 case "answer":quizAction("answer",+v);break;
 case "end-challenge":quizAction("quit");break;
 case "next-question":quizAction("next");break;
 case "quiz-read":quizAction("read");break;
 case "exit-preview":send("exitPreview");break;
 case "preview":closeSheet();send("preview");break;
 case "close-sheet":if(opened==="updateNotice")pendingVersion="";closeSheet();break;
 case "pick-access":{
   model.permissionsSelected[+v]=!model.permissionsSelected[+v];
   target.setAttribute("aria-checked",String(model.permissionsSelected[+v]));
   const count=model.permissionsSelected.filter(Boolean).length;
   app.querySelector(".help-line .state-badge").textContent="选中 "+count+" 项";
   app.querySelector('.plan-foot [data-open="consent"]').disabled=!count;
   break
 }
 case "guide-start":model.permissionsSelected=permissions.map(()=>true);go("guide");break;
 case "start-selected":{const i=model.permissionsSelected.findIndex(Boolean);if(i>=0)go(permissions[i].route);break}
 case "request-permission":{
    const enable=opened==="notificationSwitch"||current==="guide";
    closeSheet();send("permission",Number(v),{enable});break
 }
 case "recheck-service":closeSheet();send("reload");send("permission",2);break;
 case "switch-home":closeSheet();send("switchHome");break;
 case "disable-access":closeSheet();send("disableAccess");break;
 case "protect":closeSheet();send("protection",v);break;
 case "notification-off":closeSheet();send("notificationOff");break;
 case "home-result":go(v==="pass"?"checkPass":v==="missing"?"checkMissing":"checkMismatch");break;
 case "toggle-check":
   modalData.consent=!modalData.consent;
   target.setAttribute("aria-checked",String(modalData.consent));
   overlay.querySelector('[data-action="check-consent"]').disabled=!modalData.consent;
   break;
 case "check-consent":if(modalData.consent)openSheet("chooseTablet",{consent:true});break;
 case "local":announce("已选择这台平板");break;
 case "local-check":if(modalData.consent)go("advancedResult");else openSheet("adbConsent");break;
 case "enable-recovery":send("saveCode");break;
 case "disable-recovery":send("deleteCode");break;
 case "recover-password":{
    const text=id=>document.getElementById(id).value;
    const code=text("recovery-token").trim(),a=text("new-password"),b=text("new-password-again");
    if(!code||code.length>64){reportError("请填写自己的恢复码。","recovery-token");break}
    if(!/^\d{6}$/.test(a)||a!==b){reportError("请确认两次输入相同的 6 位数字。","new-password");break}
    send("resetPin",a,{code});break
 }
 case "copy":send("copy",v);break;
 case "github":send("github");break;
 case "parent-update":pendingVersion="";closeSheet();send("parent","update");break;
 case "check-update":send("check");break;
 case "download-update":closeSheet();send("download");break;
 case "install-update":send("install");break;
 case "allow-install":send("allowInstall");break;
 }
}
// Feedback never dispatches actions. Activation still goes through click and the native checks.
let held=null, launching=null, launchTimeout=0;
const releaseTimers=new Map();
function releaseButton(b){
 clearTimeout(releaseTimers.get(b));
 releaseTimers.delete(b);
 b.classList.remove("touch-down");
}
function flash(b,delay=115){
 clearTimeout(releaseTimers.get(b));
 b.classList.add("touch-down");
 releaseTimers.set(b,setTimeout(()=>releaseButton(b),delay));
}
function cancelPress(){
 if(!held)return;
 releaseButton(held.b);
 held=null;
}
function endLaunch(){
 clearTimeout(launchTimeout);
 launching?.removeAttribute("aria-busy");
 launching=null;
}
function beginLaunch(b){
 if(launching===b)return false;
 endLaunch();
 launching=b;
 b.setAttribute("aria-busy","true");
 launchTimeout=setTimeout(endLaunch,1500);
 return true;
}
function clearInteraction(){
 clearRail();
 cancelPress();
 for(const b of releaseTimers.keys())releaseButton(b);
 endLaunch();
 if(searchFrame)cancelAnimationFrame(searchFrame);
 searchFrame=0;
}
document.addEventListener("pointerdown",e=>{
 if(!e.isPrimary||e.button!==0)return;
 const b=e.target.closest("button:enabled");
 cancelPress();
 if(!b || !current || (opened&&!overlay.contains(b)))return;
 clearTimeout(releaseTimers.get(b));
 releaseTimers.delete(b);
 held={b,id:e.pointerId,x:e.clientX,y:e.clientY};
 b.classList.add("touch-down");
},{passive:true});
document.addEventListener("pointermove",e=>{
 if(held && held.id===e.pointerId && Math.hypot(e.clientX-held.x,e.clientY-held.y)>10)cancelPress();
},{passive:true});
document.addEventListener("pointercancel",cancelPress,{passive:true});
document.addEventListener("pointerup",e=>{
 if(held && held.id===e.pointerId){
    const b=held.b;held=null;
    if(b.contains(e.target))flash(b);else releaseButton(b);
 }
},{passive:true});
window.addEventListener("blur",clearInteraction);
document.addEventListener("visibilitychange",()=>{if(document.hidden)clearInteraction()});

document.addEventListener("click",ev=>{
 const b=ev.target.closest("button");
 if(!b||b.disabled||!current||opened&&!overlay.contains(b))return;
 if(!held && !b.classList.contains("touch-down"))flash(b);
 const d=b.dataset;
 if(d.open)openSheet(d.open);
 else if(d.page&&b.matches(".guardian-rail .nav-button"))chooseRail(d.page);
 else if(d.page)go(d.page);
 else if(d.action)action(d.action,d.value,b)
});
document.addEventListener("input",e=>{
 const input=e.target;
 if(input.id==="app-query"||input.id==="adult-query"){
    if(input.id==="app-query")model.filter=input.value.trim();
    else model.search=input.value;
    if(!searchFrame)searchFrame=requestAnimationFrame(()=>{searchFrame=0;markSearch()});
 }
 if(input.id==="numeric-value")for(const option of overlay.querySelectorAll("[data-action=amount]")){
    const active=option.dataset.value===input.value;
    option.classList.toggle("primary",active);option.classList.toggle("soft",!active)
 }
});
document.addEventListener("keydown",ev=>{
 if(ev.key==="Escape"){ev.preventDefault();back();return}
 if(ev.target.tagName==="INPUT"){
    if(ev.key==="Enter"){ev.preventDefault();if(ev.target.id==="numeric-value")saveNumber();else hideKeys()}
    return
 }
 if(current.startsWith("pin")&&!opened && (/^[0-9]$/.test(ev.key)||ev.key==="Backspace")){ev.preventDefault();keyPress(ev.key==="Backspace"?"删除":ev.key)}
});
window.addEventListener("resize",fit);
window.addEventListener("error",error=>send("broken","",{where:String(error.filename).split("/").pop()+":"+error.lineno}));
window.addEventListener("message",ev=>{
 if(ev.data!=="halokids-local"||channel||ev.ports.length!==1)return;
 channel=ev.ports[0];
 channel.onmessage=msg=>receive(JSON.parse(msg.data));
 send("ready")
});
fit();
