'use strict';
const $=id=>document.getElementById(id),app=$('app'),shade=$('shade'),sheet=$('sheet')
const titles=['Rescue Adventure','Secret Island'],arrows=['↑','→','↓','←']
const reduce=window.matchMedia('(prefers-reduced-motion: reduce)').matches
let mode=0,duo=0,level=1,g,faces=[0,1],hist=[],guide=-1,fx=null,won=false,canvas=null,timer=0,tipTimer=0,ctx,muted=false,storage=true
let data={};try{data=JSON.parse(localStorage.getItem('tf.trails.1')||'{}')||{}}catch(e){storage=false}
function save(){try{localStorage.setItem('tf.trails.1',JSON.stringify(data))}catch(e){storage=false}}
function book(){let k='game'+mode+duo;return data[k]||(data[k]={max:1,stars:{}})}
function sound(hz=500,delay=0){
 if(muted)return
 try{ctx=ctx||new (window.AudioContext||window.webkitAudioContext)();if(ctx.state==='suspended')ctx.resume()
 let t=ctx.currentTime+delay,a=ctx.createOscillator(),b=ctx.createGain()
 a.frequency.value=hz;a.type='sine';b.gain.setValueAtTime(.065,t);b.gain.exponentialRampToValueAtTime(.0001,t+.24);a.connect(b);b.connect(ctx.destination);a.start(t);a.stop(t+.25)}catch(e){}
}
function closeSheet(){shade.hidden=true;sheet.innerHTML=''}
function popup(title,html,back='closeSheet()'){
 sheet.innerHTML='<div class="row"><h2>'+title+'</h2><button aria-label="Close" onclick="'+back+'">×</button></div>'+html
 shade.hidden=false;sheet.scrollTop=0
}
function stop(){clearTimeout(timer);clearTimeout(tipTimer);canvas=null;fx=null;closeSheet()}
function home(){
 stop();let html='<div class="lobby"><div class="row"><span class="brand">True Find</span><button onclick="help()">How to play</button></div><h1>Choose an adventure</h1>'
 titles.forEach((title,i)=>{let rec=data['game'+i+duo];html+='<button class="cover" onclick="choose('+i+')" style="background-image:linear-gradient(transparent 25%,#0a1642cc),url('+scene[i]+')"><span><strong>'+title+'</strong><small>'+ (i?'Collect the keys':'Repair the bridge')+' · '+TOTAL+' levels</small>Level '+(rec?rec.max:1)+'</span><b>›</b></button>'})
 app.innerHTML=html+'<p>Solo or two players on this device. Choose your explorers before you start.</p></div>'
}
function help(){popup('How to play','<p><b>Rescue Adventure</b><br>Tap a block to turn it clockwise. Join the wooden paths from the explorer at the bottom to the friend at the top. The connected route lights up.</p><p><b>Secret Island</b><br>Swipe or press an arrow. Your raft glides until it reaches a rock or the shore. Collect every key, then touch the chest. Undo if you get stuck.</p><p><b>Two players</b><br>Pass the phone after each move. Work together for one score. Three stars for meeting the target without hints.</p>')}
function choose(i){mode=i;let d=data['team'+i];if(d){duo=d.duo;faces=d.faces.slice()}setup()}
function setup(){
 let html='<div class="tabs">'+['Solo','2 players'].map((n,i)=>'<button class="'+(duo===i?'selected':'')+'" onclick="duo='+i+';setup()">'+n+'</button>').join('')+'</div><p>'+(duo?'Take turns on this phone. Share one score.':'Control the adventure on your own.')+'</p>'
 for(let j=0;j<2;j++)html+='<strong>'+(duo?'Player '+(j+1):j?'Companion':'Your explorer')+'</strong><div class="crew">'+names.map((n,k)=>'<button class="'+(faces[j]===k?'selected':'')+'" onclick="pick('+j+','+k+')"><img src="'+portraits[k].src+'">'+n+'</button>').join('')+'</div><br>'
 html+='<button class="primary" onclick="begin(book().max)">Play level '+book().max+'</button><p class="center muted">'+TOTAL+' levels · Free play</p>'
 popup(titles[mode],html,'home()')
}
function pick(j,k){if(faces[1-j]===k)faces[1-j]=faces[j];faces[j]=k;setup()}
function begin(l){
 if(l<1||l>book().max||l>TOTAL)return
 stop();scrollTo(0,0);level=l;won=false;hist=[];guide=-1
 data['team'+mode]={duo,faces:faces.slice()};save()
 g=mode?island(l):rescue(l);g.pos=g.start;g.mask=0;g.hints=0
 const chapter=Math.floor((level-1)/50)
 app.innerHTML='<header><button aria-label="Games" onclick="exitGame()">‹</button>'+titles[mode]+'<button aria-label="Game menu" onclick="pause()">☰</button></header><div class="stage '+(mode?'sea':'')+'"><img alt="" class="vista" src="'+scene[mode]+'" style="filter:hue-rotate('+[0,-16,23,41,-32,12][chapter%6]+'deg)"><div class="stats"><button onclick="levels()">Level '+l+' ▾</button><span id="count" class="counter"></span></div><canvas id="board" width="840" height="940" aria-label="'+(mode?'Swipe to move the raft':'Tap to rotate each bridge piece')+'"></canvas><div class="toast" id="tip" role="status"></div></div><div class="panel"><div id="players" class="players"></div><p id="task"></p>'+(mode?'<div class="arrows">'+[3,0,2,1].map(i=>'<button id="dir'+i+'" aria-label="'+['Up','Right','Down','Left'][i]+'" onclick="move('+i+')">'+arrows[i]+'</button>').join('')+'</div>':'')+'<div class="tools"><button id="undo" onclick="undo()">↶ Undo</button><button onclick="hint()">✧ Hint</button><button onclick="begin(level)">↻ Restart</button></div></div>'
 canvas=$('board');let down
 canvas.onpointerdown=e=>{if(!e.isPrimary)return;down=[e.clientX,e.clientY];canvas.setPointerCapture(e.pointerId)}
 canvas.onpointercancel=()=>down=null
 canvas.onpointerup=e=>{
 if(!down||!e.isPrimary)return
 let dx=e.clientX-down[0],dy=e.clientY-down[1];down=null
 if(mode){if(Math.max(Math.abs(dx),Math.abs(dy))>14)move(Math.abs(dx)>Math.abs(dy)?dx<0?3:1:dy<0?0:2);else tip('Swipe to sail');return}
 let b=canvas.getBoundingClientRect(),x=(e.clientX-b.left)*420/b.width,y=(e.clientY-b.top)*470/b.height
 let best=-1,dist=Infinity
 for(let i=0;i<g.n*g.n;i++){let [u,v,k]=point(i,g.n),d=Math.max(Math.abs(x-u),Math.abs(y-v)*1.08)/k;if(d<dist){best=i;dist=d}}
 if(dist<53)move(best)
 }
 update();paint(performance.now())
}
function turn(){return duo?hist.length%2:0}
function update(){
 let a=turn(),b=faces[a]
 $('players').innerHTML='<img src="'+portraits[b].src+'"><div><strong>'+(duo?'P'+(a+1)+' · '+names[b]+'’s turn':names[b]+' · Solo')+'</strong><small>'+hist.length+' moves · Target '+g.par+'</small></div><button onclick="help()">Rules</button>'
 $('task').textContent=mode?'Swipe to slide until a rock or shore. Collect all keys, then reach the chest.':'Tap blocks to rotate. Connect the golden path from the bottom explorer to the top.'
 $('count').textContent=mode?'Keys  '+g.keys.filter((_,i)=>g.mask&(1<<i)).length+' / '+g.keys.length:'Path  '+trace(g).path.length+' tiles'
 $('undo').disabled=!hist.length
 if(mode)for(let i=0;i<4;i++)$('dir'+i).className=guide===i?'selected':''
}
function paint(t){
 if(!canvas)return
 drawBoard(canvas,g,mode,faces[turn()],faces[1-turn()],t,fx,guide)
}
let last=0
function frame(t){if(canvas&&shade.hidden&&!document.hidden&&(fx||t-last>(reduce?350:49))){last=t;paint(reduce&&!fx?0:t)}requestAnimationFrame(frame)}
requestAnimationFrame(frame)
function tip(s){clearTimeout(tipTimer);if($('tip'))$('tip').textContent=s;tipTimer=setTimeout(()=>{if($('tip'))$('tip').textContent=''},2400)}
function move(i){
 if(!canvas||won||fx||!shade.hidden)return
 let win=false,ms=195
 if(mode){
 let s=slide(g,g.pos,g.mask,i);if(!s.route.length){tip('Blocked · choose another direction');return}
 hist.push([g.pos,g.mask]);fx={route:[g.pos,...s.route]};ms=135+75*s.route.length
 if(g.mask!==s.mask){sound(1047,.1);sound(1319,.2)}
 g.pos=s.pos;g.mask=s.mask;win=s.win
 }else{
 hist.push(i);g.tiles[i]=rot(g.tiles[i]);fx={tile:i};win=trace(g).win
 }
 guide=-1;sound(mode?392:520+hist.length%5*40);tip('')
 fx.start=performance.now();fx.ms=reduce?1:ms
 timer=setTimeout(()=>{fx=null;update();paint(performance.now());if(win)finish();else if(duo)tip('Pass to '+names[faces[turn()]])},fx.ms)
}
function undo(){
 if(!hist.length||fx||won)return
 let h=hist.pop();if(mode){g.pos=h[0];g.mask=h[1]}else g.tiles[h]=rot(rot(rot(g.tiles[h])))
 guide=-1;tip('');update();sound(320)
}
function hint(){
 if(won||fx)return
 if(mode){let a=solve(g,g.pos,g.mask);if(!a){tip('Undo a move to recover the route');return}guide=a[0];tip('Sail '+arrows[guide])}
 else{guide=g.path.find(i=>g.tiles[i]!==g.target[i]);if(guide===undefined)return;tip('Turn the marked tile × '+turns(g.tiles[guide],g.target[guide]))}
 g.hints++;update();sound(730)
}
function finish(){
 won=true;let stars=hist.length<=g.par&&!g.hints?3:hist.length<=g.par*1.5&&g.hints<3?2:1
 let b=book();b.stars[level]=Math.max(stars,b.stars[level]||0);b.max=Math.min(TOTAL,Math.max(level+1,b.max));save()
 ;[523,659,784,1047].forEach((v,i)=>sound(v,.12*i))
 popup(mode?'Treasure found!':'Bridge restored!','<div class="stars">'+ '★'.repeat(stars)+'☆'.repeat(3-stars)+'</div><p class="center">'+(duo?'Team':'Solo')+' · Level '+level+' complete<br>'+hist.length+' moves · '+g.hints+' hints'+(!storage?'<br>Progress is temporary on this device.':'')+'</p><button class="primary" onclick="'+(level===TOTAL?'home()':'begin(level+1)')+'">'+(level===TOTAL?'Adventure complete':'Next level →')+'</button><div class="tabs"><button onclick="begin(level)">Replay</button><button onclick="home()">Games</button></div>','home()')
}
function levels(page=Math.floor((level-1)/25)){
 let b=book();let html='<div class="row nav"><button '+(page?'':'disabled')+' onclick="levels('+(page-1)+')">‹</button><strong>'+(page*25+1)+' – '+(page+1)*25+' / '+TOTAL+'</strong><button '+(page<59?'':'disabled')+' onclick="levels('+(page+1)+')">›</button></div><div class="levels">'
 for(let i=page*25+1;i<=page*25+25;i++)html+='<button class="'+(i===level?'selected':'')+'" '+(i>b.max?'disabled':'')+' onclick="begin('+i+')">'+i+'<small>'+'★'.repeat(b.stars[i]||0)+'</small></button>'
 popup('Level select',html+'</div><button class="primary" onclick="begin(book().max)">Continue · '+b.max+'</button>')
}
function pause(){popup('Adventure menu','<p>'+titles[mode]+' · Level '+level+'<br>'+(storage?'Completed levels save on this device.':'Storage unavailable. Keep this page open.')+'</p><button class="primary" onclick="closeSheet()">Resume</button><div class="tabs"><button onclick="muted=!muted;pause()">Sound '+(muted?'off':'on')+'</button><button onclick="levels()">Levels</button></div><div class="tabs"><button onclick="home()">Exit to games</button></div>')}
document.addEventListener('keydown',e=>{if(!shade.hidden||!mode)return;let d=['ArrowUp','ArrowRight','ArrowDown','ArrowLeft'].indexOf(e.key);if(d>=0){e.preventDefault();move(d)}})
home()
if(location.hash==='#rescue'||location.hash==='#island')choose(Number(location.hash==='#island'))
if(location.hash==='#test0'||location.hash==='#test1'){duo=1;choose(Number(location.hash==='#test1'));begin(1)}

function exitGame(){if(location.hostname==='adventure.truefind.invalid')location.href='/exit';else home()}
