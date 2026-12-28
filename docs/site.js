'use strict';
const $=q=>document.querySelector(q);
const screens=Array.from(document.querySelectorAll('.screen'));
const tabs=Array.from(document.querySelectorAll('[data-tab]'));
const dots=Array.from(document.querySelectorAll('[data-n]'));
const hero=$('#tablet'), light=$('dialog'), reduce=matchMedia('(prefers-reduced-motion: reduce)');
const label=el=>el.querySelector('h3').textContent;
let slide=0, current=0, album=screens, ticker, playing=!reduce.matches, messageTimer;
function choose(index){
  slide=(index+dots.length)%dots.length;
  const item=screens[+dots[slide].dataset.n];
  hero.href=item.href;
  const image=hero.querySelector('img');
  image.src=item.href;
  image.alt=label(item);
  hero.setAttribute('aria-label','放大查看'+label(item));
  $('#caption').textContent=label(item);
  dots.forEach((d,i)=>d.setAttribute('aria-pressed',i===slide?'true':'false'));
}
function schedule(){
  clearInterval(ticker);
  $('#play').setAttribute('aria-label',playing?'暂停轮播':'播放轮播');
  $('#play use').setAttribute('href',playing?'#i-pause':'#i-play');
  if(playing&&!document.hidden&&!light.open) ticker=setInterval(()=>choose(slide+1),6200);
}
function pause(){playing=false;schedule()}
$('#play').onclick=()=>{playing=!playing;schedule()};
dots.forEach((dot,i)=>dot.onclick=()=>{pause();choose(i)});
$('.controls').hidden=false;
document.addEventListener('visibilitychange',schedule);
reduce.addEventListener?.('change',()=>{if(reduce.matches)pause()});
schedule();
function filter(key){
  screens.forEach(card=>card.hidden=key!=='all'&&key!==card.dataset.kind);
  tabs.forEach(t=>t.setAttribute('aria-pressed',String(t.dataset.tab===key)));
}
tabs.forEach(t=>t.onclick=()=>filter(t.dataset.tab));
$('.tabs').hidden=false;
filter('kid');
function followLink(){
  const item=screens.find(el=>'#'+el.id===location.hash);
  if(item&&item.hidden){filter(item.dataset.kind);item.scrollIntoView()}
}
window.addEventListener('hashchange',followLink);
followLink();
function preview(i){
  current=(i+album.length)%album.length;
  const card=album[current];
  $('#light-title').textContent=label(card)+'　'+(current+1)+' / '+album.length;
  $('#zoomed').src=card.href;
  $('#zoomed').alt=card.querySelector('img').alt;
  $('#description').textContent=card.querySelector('p').textContent;
}
function openViewer(event,el,group){
  if(event.metaKey||event.ctrlKey||event.shiftKey||!light.showModal)return;
  event.preventDefault();
  album=group;
  preview(group.indexOf(el));
  light.showModal();
  schedule();
}
hero.onclick=e=>openViewer(e,screens[+dots[slide].dataset.n],screens);
screens.forEach(card=>card.onclick=e=>openViewer(e,card,screens.filter(s=>!s.hidden)));
$('#close').onclick=()=>light.close();
light.addEventListener('close',schedule);
light.onclick=e=>{if(e.target===light)light.close()};
$('#prev').onclick=()=>preview(current-1);
$('#next').onclick=()=>preview(current+1);
light.onkeydown=e=>{if(e.key==='ArrowLeft')preview(current-1);if(e.key==='ArrowRight')preview(current+1)};
function swipe(node,move){
  let x=0,y=0;
  node.addEventListener('touchstart',e=>{x=e.touches[0].clientX;y=e.touches[0].clientY},{passive:true});
  node.addEventListener('touchend',e=>{
    const dx=e.changedTouches[0].clientX-x,dy=e.changedTouches[0].clientY-y;
    if(!e.touches.length&&Math.abs(dx)>50&&Math.abs(dx)>1.6*Math.abs(dy))move(dx<0?1:-1)
  },{passive:true});
}
swipe(hero,step=>{pause();choose(slide+step)});
swipe($('#zoomed'),step=>preview(current+step));
function menu(open){
  $('#nav').classList.toggle('open',open);
  $('.menu').setAttribute('aria-expanded',String(open));
  $('.menu').setAttribute('aria-label',open?'收起菜单':'展开菜单');
  $('.menu use').setAttribute('href',open?'#i-close':'#i-menu');
}
$('.menu').onclick=()=>menu(!$('#nav').classList.contains('open'));
document.addEventListener('click',e=>{if(!e.target.closest('.menu'))menu(false)});
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&$('#nav').classList.contains('open')){menu(false);$('.menu').focus()}});
document.querySelectorAll('[data-copy]').forEach(b=>b.onclick=async()=>{
 const link=b.parentElement.querySelector('a');
 const text=link.href;
 try{
   await navigator.clipboard.writeText(text);
   clearTimeout(messageTimer);
   $('#copied').textContent=link.querySelector('span').firstChild.textContent+'链接已复制';
   messageTimer=setTimeout(()=>$('#copied').textContent='',2300);
 }catch{window.prompt('请手动复制分享链接',text)}
});
