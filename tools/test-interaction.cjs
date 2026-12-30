// Local UI regression test. Run with Node, Playwright and a Chromium installation.
// To use an existing browser, set HALOKIDS_CHROME to the Chrome executable.
const assert=require('node:assert/strict');
const path=require('node:path');
const fs=require('node:fs');
const {chromium}=require('playwright');
const root=path.resolve(__dirname,'../app/src/main/assets/sky');
const icon=path.resolve(__dirname,'../app/src/main/res/drawable-nodpi/design_mark.png');
async function load(browser,dir,viewport,reducedMotion){
 const p=await browser.newPage({hasTouch:true,viewport,reducedMotion,locale:"zh-CN"});
 const errors=[];
 p.on("pageerror",e=>errors.push(e.message));
 await p.route('**/*',route=>{
    const url=new URL(route.request().url());
    if(url.origin!=="https://halokids.invalid")return route.abort();
    const f=path.resolve(dir,url.pathname.slice(1));
    return route.fulfill({path:f.startsWith(dir+"/") && fs.existsSync(f)?f:icon});
 });
 await p.goto("https://halokids.invalid/index.html");
 await p.evaluate(()=>{
  window.fixture={date:"6 月 1 日",greeting:"早上好",group:"learn",version:"2.0.0",guideMask:31,
    configured:true,firstSetup:false,isAdult:false,remaining:46,dayFraction:.77,seconds:1200,fraction:1,
    daily:60,dailyExtra:0,session:20,quizEnabled:true,bonus:3,count:3,target:2,awards:2,
    voice:[true,true,true,true,true],grants:[true,true,true,true,true],restMinutes:5,from:"08:00",to:"21:00",
    items:Array.from({length:120},(_,i)=>["应用"+i,"3-"+i,["learn","story","play"][i%3]])};
  window.eventsSent=[];channel={postMessage:m=>eventsSent.push(JSON.parse(m))};
  window.atPage=(page,token=1,properties={})=>receive({...fixture,token,page,...properties});
  atPage("home");
 });
 return {p,errors};
}
async function interaction(browser,viewport,reducedMotion){
 const {p,errors}=await load(browser,root,viewport,reducedMotion);
 const tile=p.locator(".app-tile").first(), bounds=await tile.boundingBox();
 const x=bounds.x+bounds.width/2,y=bounds.y+bounds.height/2;
 const c=await p.context().newCDPSession(p);
 const touch=(type,points)=>c.send("Input.dispatchTouchEvent",{type,touchPoints:points});
 await touch("touchStart",[{x,y}]);
 assert(await tile.evaluate(b=>b.classList.contains("touch-down")&&getComputedStyle(b).boxShadow!=="none"));
 if(reducedMotion==="reduce")assert.equal(await tile.evaluate(b=>getComputedStyle(b).transform),"none");
 await touch("touchMove",[{x,y:y-45}]);
 await touch("touchCancel",[]);
 assert(await p.evaluate(()=>!held && !app.querySelector(".touch-down") && eventsSent.length===0));
 await p.touchscreen.tap(x,y);
 assert(await p.evaluate(()=>eventsSent.length===1&&eventsSent[0].op==="launch"&&!!app.querySelector(".app-tile[aria-busy=true]")));
 await p.evaluate(()=>{
   function check(condition,name){if(!condition)throw Error(name)}
   const get=s=>document.querySelector(s);
   receive({event:"sheet",value:"appGone"});
   check(!get(".app-tile[aria-busy=true]")&&opened==="appGone","failed launch");
   closeSheet();
   const arc=get(".time-arc"),grid=get(".tile-grid"),bar=get(".segments");
   const shelf=get(".shelf-scroll");shelf.scrollTop=190;
   get('.segment[data-value=story]').click();
   check(eventsSent.at(-1).op==="group" && model.group==="learn","wait for native group");
   const storyRequest=eventsSent.length;
   get('.segment[data-value=learn]').click();
   check(eventsSent.length===storyRequest+1 && eventsSent.at(-1).op==="group" &&
         eventsSent.at(-1).value==="learn" && model.group==="learn","retain return tap before native response");
   receive({event:"shelf",value:"story"});
   check(bar.dataset.group==="story" && get(".tile-grid:not([hidden]) .app-tile").dataset.value==="1" && shelf.scrollTop===0,"group");
   receive({event:"shelf",value:"learn"});
   check(get(".tile-grid")===grid && get(".time-arc")===arc && get(".segments")===bar,"shelf reuse");
   check(bar.dataset.group==="learn" && get('.segment[aria-pressed=true]').dataset.value==="learn","last group wins");
   atPage("paused",2,{seconds:854,remaining:33,fraction:.71,dayFraction:.55,lightEffects:true});
   check(get(".time-arc")===arc && get(".tile-grid")===grid && get(".clock-text h2").textContent==="14:14" &&
         get(".daily-value").textContent==="33分钟" && get(".time-balance p").textContent.includes("暂停"),"pause patch");
   atPage("paused",2,{seconds:849,remaining:33,dailySeconds:1975,fraction:.70,dayFraction:.548});
   check(get(".daily-value").textContent==="32分55秒" && get(".clock-text h2").textContent==="14:09","exact short use");
   atPage("paused",2,{seconds:7,remaining:1,dailySeconds:7,fraction:.01,dayFraction:.001});
   check(get(".daily-value").textContent==="7秒","last minute");
   atPage("home",3);
   check(get(".time-arc")===arc && get(".tile-grid")===grid && !get(".time-balance p").textContent.includes("暂停"),"home patch");
   for(const group of ["learn","story"]){
     atPage("home",1,{group,items:[["积木","4-2","play"]]});
     check(!grid.isConnected,"revoked app cleared");
     const shortcut=get(".empty-state button");
     check(shortcut.dataset.value==="play" && shortcut.innerText.includes("玩一会儿"),"empty shortcut targets a populated shelf");
     shortcut.click();
     check(eventsSent.at(-1).op==="group" && eventsSent.at(-1).value==="play","empty shortcut requests play");
     receive({event:"shelf",value:"play"});
     check(get(".app-tile").innerText.includes("积木"),"empty shortcut opens app list");
   }
   atPage("home",1,{items:[]});
   check(!get('.empty-state [data-action="group"]') && get('.empty-state [data-page="pin"]'),"no apps keep parent action");
   atPage("parent",2);
   const rail=get(".guardian-rail"),lock=get(".parent-tools");
   get('.nav-button[data-page="time"]').click();
   get('.nav-button[data-page="apps"]').click();
   check(eventsSent.at(-1).value==="time","wait for pending token");
   atPage("time",30);
   check(eventsSent.at(-1).value==="apps" && eventsSent.at(-1).token===30,"rapid navigation");
   atPage("apps",3);
   check(get(".guardian-rail")===rail && get(".parent-tools")===lock && get("[aria-current]").dataset.page==="apps","guardian");
   const row=get('.app-row[data-value="44"]');
   const list=get(".apps-list");list.scrollTop=528;
   const top=list.scrollTop;
   row.click();
   check(row.getAttribute("aria-pressed")==="true","selection");
   const group=document.querySelector((opened?"#overlay":"#app")+' [data-action="assign-group"][data-value="none"]');
   group.click();
   check(eventsSent.at(-1).item==="3-44" && !model.assignments.includes("none"),"no optimistic changes");
   receive({event:"assignment",value:"3-44:none"});
   check(get(".apps-list")===list && list.scrollTop===top && group.getAttribute("aria-checked")==="true" && row.innerText.includes("不允许")&&get(".apps-browser small").textContent.includes("119"),"inline update");
   receive({event:"assignment",value:"2-44:play"});
   check(model.assignments[44]==="none","stale catalog");
   closeSheet();
   model.filter="应用119";markSearch();
   check(get(".app-row:not([hidden])").dataset.value==="119" && document.querySelectorAll(".app-row:not([hidden])").length===1,"search");
   check(model.selectedApp===119 && !opened,"filter selects only visible application");
   model.filter="没有结果的名称";markSearch();
   check(get(".assignment-desktop").inert && !opened,"no assignment when empty");
   model.filter="";markSearch();
   check(!get(".assignment-desktop").inert,"restored assignment");
   check(get('.app-row[data-value="44"]')===row,"retained rows");
   atPage("system",60,{adminAvailable:true,switchProtection:false});
   const panel=get(".guardian-body");
   get('[data-open="childProtection"]').click();
   get('[data-open="switchGuard"]').click();
   check(opened==="switchGuard","opt-in explanation");
   get('[data-action="protect"][data-value="switchOn"]').click();
   check(eventsSent.at(-1).op==="protection" && eventsSent.at(-1).value==="switchOn" && !model.switchProtection,"no optimistic grants");
   get('[data-open="childProtection"]').click();
   get('[data-open="removalGuard"]').click();
   check(!model.adminActive && opened==="removalGuard","system confirmation");
   get('[data-value="adminOn"]').click();
   check(eventsSent.at(-1).value==="adminOn"&&!model.adminActive,"admin requires consent");
   atPage("parent",61,{items:[],counts:{learn:2,story:3,play:4}});
   check(app.textContent.includes("9 个可用"),"overview aggregate");
   openSheet("childPreview");
   check(overlay.textContent.includes("3 个应用"),"category counts");
   closeSheet();
   atPage("system",62,{adminAvailable:true,switchProtection:false});
   check(panel===get(".guardian-body"),"reuse unchanged page");
   atPage("system",62,{grants:[false,false,false,false,false]});
   check(panel!==get(".guardian-body"),"refresh changed permission status");
   check(app.textContent.includes("防跳过未开启"),"opt-in is distinct from permissions");
   atPage("system",62,{switchProtection:true,switchArmed:true,grants:[true,true,true,false,true]});
   check(app.textContent.includes("辅助防跳过"),"mention optional foreground confirmation");
   atPage("system",62,{switchProtection:true,switchArmed:false});
   check(app.textContent.includes("回到儿童首页后开始守护"),"not yet armed");
   atPage("guide",63,{configured:false,grants:[false,false,false,false,false]});
   get('.guide-copy [data-page="welcome"]').click();
   check(eventsSent.at(-1).op==="finishGuide","first run can skip");
   atPage("voice",4);
   const sw=get('[data-action="voice-toggle"]');
   sw.click();atPage("voice",4,{voice:[false,true,true,true,true]});
   check(sw.isConnected && sw.getAttribute('aria-checked')==="false","live switch");
   receive({event:"previewVoice",value:"playing"});
   check(!!get(".wave.sounding")&&get('[data-action="listen"]').textContent.includes("正在试听"),"preview");
   receive({event:"previewVoice",value:"idle"});
   check(!get(".wave.sounding"),"idle");
   atPage("permissionPlan",5);
   const options=document.querySelectorAll('[data-action="pick-access"]');
   for(const b of options)if(b.getAttribute("aria-checked")==="true")b.click();
   check(get('.plan-foot [data-open="consent"]').disabled && options[0].isConnected && mask()===0,"no permissions");
   options[3].click();check(mask()===8 && !get('.plan-foot [data-open="consent"]').disabled,"permission toggle");
   openSheet("adbConsent");get('[data-action="toggle-check"]').click();
   check(!get('[data-action="check-consent"]').disabled,"consent");
   closeSheet();
   atPage("guide",51,{configured:false,firstSetup:true,guideMask:31});
   get('.guide-list [data-page="guideAccess"]').click();
   check(eventsSent.at(-1).op==="step" && eventsSent.at(-1).value==="guideAccess" &&
         eventsSent.at(-1).mask===31 && eventsSent.at(-1).token===51,"first-run permission navigation");
   atPage("guideHome",52,{guideMask:18});
   check(document.querySelectorAll(".guide-list .nav-button").length===2,"only chosen permission steps");
   get('.guide-list [data-page="guideOverlay"]').click();
   check(eventsSent.at(-1).op==="step" && eventsSent.at(-1).value==="guideOverlay" &&
         eventsSent.at(-1).mask===18 && eventsSent.at(-1).token===52 && !waitingRail,"permission navigation keeps selection");
   atPage("quizRules",53,{age:"1–3 岁",subject:"混合"});
   get('[data-action="sample"]').click();
   check(eventsSent.at(-1).op==="sample","open preview");
   const preview={voiceOn:true,challenge:"33",textualQuiz:true,question:{
      scene:[["🐈","小猫","cat"],["🐈","小猫","cat"]],stars:0,prompt:"数一数，小猫有多少？",
      answers:[["1","1",""],["2","2",""],["3","3",""]],correct:1,explain:"一共有两只。"}};
   receive({event:"sample",value:JSON.stringify(preview)});
   check(opened==="sample" && document.querySelectorAll(".prompt-item").length===2,"trial scene loaded");
   const start=eventsSent.length;
   get('[data-action="sample-read"]').click();
   get('.answer[data-value="0"]').click();
   check(get(".answer.correct").dataset.value==="1" && get(".sample-feedback").textContent.includes("两只"),"practice answer");
   get('[data-action="sample-answer"][data-value="1"]').click();
   check(!get(".answer.incorrect") && get(".sample-feedback").textContent.includes("答对"),"practice retry");
   check(eventsSent.slice(start).every(e=>e.op==="sampleSound"&&e.sampleId==="33"),"no time or score message in preview");
   closeSheet();check(eventsSent.at(-1).op==="sampleEnd","end sample");
   atPage("adult",6,{isAdult:true});
   receive({event:"sample",value:JSON.stringify(preview)});
   check(!opened,"stale trial ignored");
   const first=get(".app-tile");
   model.search="不存在";markSearch();
   check(get(".all-apps").classList.contains("no-match") && get(".all-apps .no-results").offsetHeight>0,"no match");
   get(".all-apps .no-results button").click();
   check(first===get(".app-tile") && !first.hidden,"adult reset");
   atPage("parent",7);
   get('.nav-button[data-page="time"]').click();
   get('.nav-button[data-page="voice"]').click();
   const prior=eventsSent.length;
   receive({event:"redact"});
   check(waitingRail===null && !queuedRail && eventsSent.length===prior,"stale navigation cleared");
   check(panelCache.size===0 && !apps.length && !app.children.length && !overlay.children.length && !held && !launching,"privacy");
   receive({event:"assignment",value:"3-44:play"});
   check(!app.children.length,"late update");
 });
 assert.deepEqual(errors,[]);
 await p.close();
 console.log("PASS",viewport,reducedMotion);
}
async function main(){
 const browser=await chromium.launch({headless:true,executablePath:process.env.HALOKIDS_CHROME||undefined});
 try{
    await interaction(browser,{width:1280,height:752},"no-preference");
    await interaction(browser,{width:720,height:948},"reduce");
 }finally{await browser.close()}
}
if(require.main===module)main().catch(e=>{console.error(e);process.exitCode=1});
module.exports={load};
