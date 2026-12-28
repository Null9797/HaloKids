// Original scalable scenery. Each surface samples the same scene, with independent day and evening palettes.
const illustration = (view, content, extra="") => `<svg aria-hidden="true" focusable="false" viewBox="${view}" class="drawing ${extra}">${content}</svg>`;
function grad(id,a,b,radial=false){
  const tag=radial?"radialGradient":"linearGradient";
  return `<${tag} id="${id}" ${radial?'cx=".28" cy=".08" r=".94"':'x1="0" x2=".24" y1="0" y2="1"'}><stop stop-color="${a}"/><stop offset="1" stop-color="${b}"/></${tag}>`;
}
const twinkle=(x,y,r=8,c="#fff")=>`<path transform="translate(${x} ${y}) scale(${r/10})" fill="${c}" d="M0-11C2-2 2-2 10 0C2 2 2 2 0 11C-2 2-2 2-10 0C-2-2-2-2 0-11Z"/>`;
const cloud=(x,y,s,o=1)=>`<g transform="translate(${x} ${y}) scale(${s})" opacity="${o}"><path fill="url(#nimbus)" d="M35 88C-1 87-2 43 32 43C35 11 74-10 106 13C121 23 123 32 126 38C144 23 177 31 182 57C212 54 220 88 190 88Z"/></g>`;
const birds=(x,y,s=1)=>`<g transform="translate(${x} ${y}) scale(${s})" stroke="#3866a4" stroke-width="3.4" fill="none" stroke-linecap="round"><path d="M0 10q11-2 19 8 2-14 16-18m7 23q7-3 11 2 3-9 10-11"/></g>`;
function wallpaper(){
  return `<svg aria-hidden="true" class="wallpaper" viewBox="0 0 1440 960" preserveAspectRatio="none">
    <defs>${grad("nimbus","#fff","#f5fcff")}${grad("rangeA","#8cc5ff","#dbedff")}${grad("rangeB","#6ea8fa","#badaff")}${grad("rangeC","#54c9d0","#80ddb8")}${grad("rangeD","#3eb99f","#69d2ad")}
    <linearGradient id="dawn" x2=".88" y2=".23"><stop stop-color="#c5edff"/><stop offset=".54" stop-color="#99d5ff"/><stop offset="1" stop-color="#9ab7f4"/></linearGradient>
    <linearGradient id="haze" x2="0" y2="1"><stop stop-color="#edfcff" stop-opacity="0"/><stop offset=".7" stop-color="#eefaff"/><stop offset="1" stop-color="#fff1d7"/></linearGradient>
    <radialGradient id="ray"><stop stop-color="#fffad4"/><stop offset="1" stop-color="#ffefbe" stop-opacity="0"/></radialGradient>
    </defs>
    <rect width="1440" height="960" fill="url(#dawn)"/><rect width="1440" height="960" fill="url(#haze)"/>
    <circle cx="90" cy="266" r="432" fill="url(#ray)" opacity=".73"/>
    <g class="sky-detail">
    ${cloud(-153,103,1.8,.84)+cloud(267,49,.83,.62)+cloud(1202,93,1.5,.88)+cloud(750,-48,.95,.36)+cloud(928,276,1,.69)}
    <path stroke="#fff" stroke-width="2.4" opacity=".8" stroke-linecap="round" fill="none" stroke-dasharray="4 10" d="M-80 620C125 200 468 14 546 69S419 182 481 87Q531 14 687 29"/>
    <g transform="translate(684 25) rotate(8)"><path fill="#fff" d="M0 7 60-8 35 29 24 17 16 25 14 13Z"/><path fill="#7ca7df" d="m16 25-2-12 46-21-38 25Z"/><path fill="#5793cd" d="m16 25 6-8 5 3z"/></g>
    ${birds(824,66,.7)+birds(1150,213,.72)}
    ${twinkle(235,30,8)+twinkle(905,40,5)+twinkle(1094,112,10)+twinkle(623,153,9)}
    ${cloud(-169,464,2.11)+cloud(1243,425,1.8,.8)}
    </g>
    <path fill="url(#rangeA)" d="M0 616Q112 563 304 673T784 688T1216 587Q1358 541 1440 602V960H0Z"/>
    <path fill="url(#rangeB)" d="M0 716C280 571 506 852 826 732S1206 818 1440 616V960H0Z"/>
    <path fill="url(#rangeC)" d="M0 778C375 652 523 964 846 850S1162 837 1440 726V960H0Z"/>
    <path fill="url(#rangeD)" d="M0 856Q75 804 326 904T956 925Q1290 763 1440 828V960H0Z"/>
    <path fill="#a0e5b9" d="M0 876C262 1030 600 840 915 937S1360 849 1440 904V960H0Z"/>
    <g fill="#fff9dd">${Array.from({length:35},(_,i)=>`<circle cx="${(i*221)%1440}" cy="${924+Math.sin(i*17)*30}" r="${i%4+1}"/>`).join("")}</g>
    </svg>`;
}
function landscape(){
  return `<svg class="scene" viewBox="0 0 410 320" aria-hidden="true" preserveAspectRatio="xMidYMid slice">
   <defs>${grad("farPeak","#80c0ff","#d6f2ff")}${grad("nearPeak","#50bdc9","#abebcd")}${grad("meadow","#47c299","#98e2a6")}${grad("grass","#93dfb1","#d6f8cf")}</defs>
   ${cloud(-100,76,1.13,.92)+cloud(298,40,.83,.82)+cloud(260,132,1.03,.91)}
   ${birds(360,27,.48)+birds(55,91,.32)}
   <path fill="url(#farPeak)" d="M-20 200Q77 135 130 205T284 205Q354 124 441 156V351H-20Z"/>
   <path fill="url(#nearPeak)" d="M-20 186C110 177 177 266 253 224Q363 162 430 212V340H-20Z"/>
   <path fill="url(#meadow)" d="M-20 232Q63 191 165 244T430 193V331H-20Z"/>
   <g class="windmill" transform="translate(318 201) scale(.68)">
    <path d="M-17 0-9-49H8L16 0" fill="#fffdf3"/><path fill="#ff9d67" d="m-15-47 15-14 15 14Z"/>
    <path stroke="#588caf" stroke-width="5" stroke-linecap="round" d="M-1 0v-7"/>
    <g transform="translate(0 -45) rotate(-20)" fill="#fff">
      ${[0,90,180,270].map(a=>`<path transform="rotate(${a})" d="M-2-2-4-38 6-35 6-16 2-2Z" stroke="#729bc0" stroke-width=".75"/>`).join("")}<circle r="5" fill="#fd9557"/>
    </g>
   </g>
   ${[[32,228,1],[52,222,.73],[295,242,.65],[373,233,.9],[398,219,.72]].map(([x,y,s])=>`<g transform="translate(${x} ${y}) scale(${s})"><path stroke="#82644d" stroke-width="4" d="M0 0v-24"/><path fill="#24a58c" d="M0-52C-9-52-31-7 0-10 31-7 9-52 0-52Z"/><path fill="#43c09a" d="M0-52C-9-52-31-7 0-10Z"/></g>`).join("")}
   <path fill="url(#grass)" d="M-20 211C99 208 168 315 294 249Q380 199 430 220V342H-20Z"/>
   <path fill="#d4f2b7" d="M-20 266C170 235 287 345 430 253V340H-20Z"/>
   ${Array.from({length:25},(_,i)=>`<ellipse cx="${(i*83)%410}" cy="${259+Math.sin(i*17)*19}" rx="${i%3+1}" ry="2" fill="${i%3?'#fffdec':'#ffd167'}"/>`).join("")}
   </svg>`;
}
// The four welcome illustrations. Installed apps always use Android-provided icons.
const welcomeArt=[
  ["#83c0ff","#3265e4",'<path fill="#224ba4" d="m12 24 38 6 38-6v55l-38 4-38-4Z"/><path fill="#fff" d="M12 22Q36 17 50 31 64 17 88 22V72Q69 68 50 79 31 68 12 72Z"/><path fill="#dbeeff" d="M50 31 50 79Q31 68 12 72V65Q27 61 44 70L44 27Z"/><path d="M60 22V49l7-6 7 6V20" fill="#ff9862"/><path d="M22 35l13 3m-13 8 13 3" stroke="#77aff9" stroke-width="4" stroke-linecap="round"/>'],
  ["#ffb898","#f05d7f",'<path fill="#fffbdf" d="M27 24C64 1 98 42 78 60 70 68 59 60 57 67 54 76 61 84 46 85 12 85 1 42 27 24Z"/><circle cx="43" cy="29" r="7" fill="#ff8e51"/><circle cx="28" cy="44" r="7" fill="#fa5c75"/><circle cx="32" cy="64" r="7" fill="#55acfa"/><circle cx="62" cy="36" r="7" fill="#7dd2ab"/><path d="m54 62 28-40q9-7 8 1L62 68" fill="#6751af"/><path d="M64 65Q59 76 42 75C54 67 46 59 58 59Z" fill="#5276e8"/>'],
  ["#91d6ff","#4e83eb",'<circle cx="26" cy="30" r="14" fill="#91563e"/><circle cx="74" cy="30" r="14" fill="#91563e"/><ellipse cx="50" cy="53" rx="35" ry="32" fill="#ffbb73"/><ellipse fill="#fff4cf" cx="50" cy="63" rx="18" ry="14"/><g fill="#51352b"><circle cx="35" cy="48" r="4"/><circle cx="65" cy="48" r="4"/><ellipse cx="50" cy="58" rx="6" ry="4"/></g><path d="M50 59v6m-7-1q7 7 14 0" fill="none" stroke="#633f3b" stroke-width="3" stroke-linecap="round"/>'],
  ["#ff939b","#e93973",'<g fill="#fff"><path d="M31 70V30L78 18V62H71V34L38 42V70Z"/><ellipse cx="26" cy="71" rx="12" ry="10"/><ellipse cx="66" cy="63" rx="12" ry="10"/></g>'],
];
function welcomeSymbol([from,to,drawing]){
 return `<span class="app-glyph" aria-hidden="true" style="--from:${from};--to:${to}">${illustration("0 0 100 100",drawing)}</span>`;
}
function shapedSun(){
 return illustration("0 0 52 52",`<g stroke-width="4" stroke="#ffac38" stroke-linecap="round">${Array.from({length:8},(_,i)=>`<path transform="rotate(${i*45} 26 26)" d="M26 3v4"/>`).join("")}</g><circle fill="#ffbc38" cx="26" cy="26" r="14"/><circle fill="#ffd35a" cx="26" cy="24" r="12"/>`,"sunmark");
}
function littleHouse(){
 return illustration("0 0 48 48",'<rect x="29" y="6" width="7" height="14" rx="2" fill="#336dd9"/><rect x="7" y="18" width="34" height="26" rx="7" fill="#4386f4"/><path d="m4 22 17-15q3-3 6 0l17 15" fill="#4386f4" stroke="#6eb2ff" stroke-width="7" stroke-linecap="round"/><path fill="#f4faff" d="M18 44V33a6 6 0 0 1 12 0V44Z"/><circle cx="24" cy="20" r="4" fill="#ffe49c"/>',"house-pic")
}
function gem(symbol,tone="sky"){
 return `<span class="gem ${tone}" aria-hidden="true">${glyph(symbol)}</span>`;
}


// Nine original picture cards, matched by name to the bundled audio samples.
function questionArt(word){
 const wheel=(x,y,r)=>`<circle cx="${x}" cy="${y}" r="${r}" fill="#284767"/><circle cx="${x}" cy="${y}" r="${r*.59}" fill="#ffce62"/><circle cx="${x}" cy="${y}" r="${r*.24}" fill="#fff4d9"/>`;
 const spokes=x=>`<circle cx="${x}" cy="98" r="32" stroke="#2a4866" stroke-width="8" fill="#fff9"/><circle cx="${x}" cy="98" r="26" stroke="#9dc2db" stroke-width="2" fill="none"/><path stroke-width="1.5" stroke="#b3c8da" d="M${x-25} 98h50M${x} 73v50M${x-18} 80l36 36M${x-18} 116l36-36"/>`;
 const train=`<rect x="16" y="50" width="82" height="59" rx="11" fill="#fa685a"/><path d="M27 47h61v37H27Z" fill="#ffbc58"/><rect x="26" y="44" width="32" height="36" rx="6" fill="#ecfbff"/><rect x="62" y="44" width="20" height="36" rx="6" fill="#ecfbff"/><rect x="10" y="27" width="91" height="18" rx="9" fill="#3776e8"/><rect x="119" y="43" width="24" height="34" fill="#354e7b"/><rect x="112" y="36" width="38" height="12" rx="6" fill="#45629c"/><rect x="88" y="67" width="78" height="44" rx="14" fill="#488cf8"/><rect x="141" y="69" width="26" height="40" rx="9" fill="#fa7453"/><rect x="16" y="99" width="154" height="13" rx="5" fill="#ef9f39"/>${wheel(56,112,22)+wheel(115,115,16)+wheel(151,115,16)}<circle cx="161" cy="85" r="8" fill="#ffdf70"/><circle cx="136" cy="21" r="8" fill="#bbddef"/><circle cx="153" cy="10" r="6" fill="#b4dafa"/>`;
 const plane=`<g transform="rotate(-13 90 80)"><path fill="#4785ed" d="M79 68 50 12H68L120 68ZM14 35H30L57 62H19Z"/><path d="M14 62H132C161 62 178 82 178 88 178 98 168 103 153 103H62Q27 103 14 62Z" fill="#c4eaff"/><path d="M14 62H132Q153 63 166 75H19Z" fill="#fff"/><path fill="#2458c3" d="M64 103H154Q172 103 177 91H36Z"/><path fill="#ff9057" d="M82 89 49 137H74L123 89Z"/><path fill="#175dc2" d="M134 66H149L163 74H137Z"/><g fill="#2e77ce">${[47,64,81,98,115].map(x=>`<circle cx="${x}" cy="78" r="5"/>`).join("")}</g></g>`;
 const bike=spokes(45)+spokes(145)+`<g stroke-linejoin="round" stroke-linecap="round" fill="none"><path stroke="#f46d4e" stroke-width="8" d="M45 98 72 58H132L90 98H45M90 98 66 39"/><path d="M145 98 123 31 142 27" stroke="#2ca497" stroke-width="8"/><path d="M129 30 145 26M53 37H75" stroke-width="9" stroke="#304760"/><circle cx="90" cy="98" r="9" fill="#ffbd45" stroke="#fffbe7" stroke-width="3"/><path d="m90 98 8 14h9" stroke="#345474" stroke-width="5"/></g>`;
 const watermelon=`<path fill="#279476" d="M19 112Q11 37 91 17q86 16 78 95Z"/><path d="M26 107Q41 31 91 24q58 15 71 83Z" fill="#b7eb97"/><path d="M34 101Q47 40 91 30Q140 46 154 101Z" fill="#fb685e"/><path d="M38 103h113" stroke="#ffb092" stroke-width="7" stroke-linecap="round"/>${[[90,50],[63,68],[115,68],[80,85],[132,85],[51,85],[105,85]].map(([x,y])=>`<ellipse fill="#4d3746" cx="${x}" cy="${y}" rx="3" ry="5"/>`).join("")}`;
 const grapes=`<path fill="#3fa76e" d="M98 48Q61 49 54 7Q93 5 98 48M96 41Q134 51 147 12Q105 6 96 41"/><path d="M92 46Q94 23 88 10" fill="none" stroke="#679137" stroke-width="6"/>${[[98,115],[76,96],[108,91],[127,66],[60,64],[90,67],[72,41],[108,37],[78,73],[104,74],[92,48]].map(([x,y],i)=>`<circle cx="${x}" cy="${y}" r="20" fill="${["#6a4dc3","#805bda","#8866e0"][i%3]}"/><circle cx="${x-6}" cy="${y-6}" r="6" fill="#fff3"/>`).join("")}`;
 const banana='<path d="M41 18q7 98 112 64Q85 164 35 65L28 16Z" fill="#f2a634"/><path d="M61 18q6 87 109 63Q116 141 55 77L44 18Z" fill="#ffdb49"/><path d="M32 16Q29 107 150 104Q63 168 25 80L20 18Z" fill="#ffcc37"/><path d="M21 73Q68 137 141 106Q68 155 28 90Z" fill="#ffee80"/><path d="M20 23h44" stroke="#a88942" stroke-width="11" stroke-linecap="round"/>';
 function pet(t){
 const base=t===0?"#ffc584":t===1?"#ffb059":"#fff";
 const ears=t===0?'<path d="M53 32C-10 50 12 136 56 97M135 32C198 50 176 136 132 97" fill="#ab6338"/>':t===1?'<path d="M37 72 38 13 91 47 147 13 150 78" fill="#ffae58"/><path d="M46 52 47 28 72 46M118 48 138 28 140 60" fill="#ff846a"/>':'<g stroke="#fff" stroke-width="11" fill="#ffb1c4"><ellipse cx="69" cy="46" rx="16" ry="40" transform="rotate(-16 69 46)"/><ellipse cx="120" cy="46" rx="16" ry="40" transform="rotate(16 120 46)"/></g>';
 return `${ears}<ellipse cx="94" cy="${t===2?90:80}" rx="57" ry="${t===2?44:54}" fill="${base}"/>${t<2?'<ellipse cx="94" cy="104" rx="31" ry="25" fill="#fff2d5"/>':""}<g fill="#4a3547"><ellipse cx="70" cy="82" rx="5.5" ry="7"/><ellipse cx="118" cy="82" rx="5.5" ry="7"/><ellipse cx="94" cy="95" rx="7" ry="5"/></g><g fill="#ff958f" opacity=".8"><ellipse cx="56" cy="98" rx="9" ry="5"/><ellipse cx="131" cy="98" rx="9" ry="5"/></g><path d="M94 97v7m-13 1q6 10 13-1 6 11 13 1" stroke="#4a3547" stroke-width="3.5" stroke-linecap="round" fill="none"/>${t===1?'<path d="M46 93 20 89m25 14-24 7m119-16 25-6m-24 14 25 7" fill="none" stroke="#965e3d" stroke-linecap="round" stroke-width="4"/>':""}`;
 }
 return illustration("0 0 188 144",({火车:train,飞机:plane,自行车:bike,西瓜:watermelon,葡萄:grapes,香蕉:banana,小狗:pet(0),小猫:pet(1),小兔:pet(2)})[word],"picture-drawing");
}
function starCloud(sleep=false){
 return `<div class="dream">${illustration("0 0 380 280",`${cloud(-4,153,1.03,.79)+cloud(172,132,1,.88)+cloud(65,168,1.29,.99)+twinkle(56,105,12,"#fff1b6")+twinkle(318,47,15,"#fff5bd")+twinkle(338,98,6)+twinkle(114,36,6)+twinkle(293,125,9)}`,"dream-cloud")}${art(sleep)}</div>`;
}
