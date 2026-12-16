const names=['Aarav','Aditi','Arjun','Meera'],portraits=names.map(name=>{let a=new Image();a.src=name+'.jpg';return a})
const scene=['ridge.webp','lagoon.webp']
let c
function rr(x,y,w,h,r,f){
 r=Math.min(r,h/2,w/2);c.beginPath();c.moveTo(x+r,y);c.arcTo(x+w,y,x+w,y+h,r);c.arcTo(x+w,y+h,x,y+h,r);c.arcTo(x,y+h,x,y,r);c.arcTo(x,y,x+w,y,r);c.closePath();c.fillStyle=f;c.fill()
}
function oval(x,y,w,h,f){c.fillStyle=f;c.beginPath();c.ellipse(x,y,w,h,0,0,Math.PI*2);c.fill()}
function grad(y,h,...colors){let t=c.createLinearGradient(0,y,0,y+h);colors.forEach((v,i)=>t.addColorStop(i/(colors.length-1),v));return t}
function orb(x,y,r,a,b){let t=c.createRadialGradient(x-r*.3,y-r*.45,.5,x,y,r);t.addColorStop(0,a);t.addColorStop(1,b);oval(x,y,r,r,t)}
function at(x,y,scale,fn){c.save();c.translate(x,y);c.scale(scale,scale);fn();c.restore()}
function stone(x,y,s){at(x,y,s,()=>{oval(1,17,39,17,'#14576166');rr(-33,-27,66,55,22,grad(-22,50,'#909cbd','#435377'));rr(-32,-31,60,45,18,grad(-30,42,'#dddce9','#7e90a6'));rr(-23,-24,28,6,3,'#ffffff73');orb(17,12,13,'#acb7c0','#586780');orb(-23,-21,10,'#c7ed6e','#55a450');orb(-11,-24,7,'#d6f171','#5eb252')})}
function key(t){
 c.save();c.translate(0,-6+3*Math.sin(t/360));c.rotate(.74)
 for(let j=0;j<3;j++){
 let col=['#995019','#ffb321','#fff68b'][j];c.translate(-1,-1)
 rr(-5,-7,10,35,3,col);rr(0,18,15,8,2,col);rr(0,9,10,6,1,col)
 c.beginPath();c.arc(0,-13,13,0,Math.PI*2);c.strokeStyle=col;c.lineWidth=8-j*1.3;c.stroke()
 }
 c.restore()
}
function chest(open){
 rr(-32,-19,64,48,10,'#813b1b');rr(-30,-23,60,46,8,grad(-21,44,'#ffcb55','#bf4d21'));rr(-33,-27,66,24,9,grad(-27,24,'#ffce55','#ca5424'))
 for(let x of [-26,17])rr(x,-25,9,48,4,'#ffdc56')
 rr(-33,-6,66,7,2,'#ffeb8c');rr(-9,-8,18,18,5,'#ffcd38');oval(0,0,4,5,open?'#14985b':'#6c3728')
 if(open){orb(0,-25,13,'#ecff97','#17c285')}
}
function actor(face,t,active){
 oval(0,13,33,10,'#08384a4a')
 c.translate(0,Math.sin(t/340)*1.8)
 for(let x of [-10,10]){rr(x-8,1,16,13,6,'#582e37');rr(x-7,0,14,9,4,'#945944')}
 rr(-19,-24,38,31,12,grad(-24,31,'#ffc462','#eb6925','#a53a35'))
 for(let x of [-20,20])orb(x,-6,7,'#ffdbad','#c66e51')
 rr(-24,-18,48,10,4,active?'#6534ce':'#00a791')
 c.save();c.beginPath();c.arc(0,-41,31,0,Math.PI*2);c.clip()
 let im=portraits[face];if(im.naturalWidth)c.drawImage(im,-37,-73,74,74)
 c.restore();c.strokeStyle='#fff';c.lineWidth=3;c.stroke()
}
function bridgeTile(mask,lit){
 rr(-47,-40,94,91,17,'#18496159');rr(-46,-44,92,88,16,'#744729');rr(-46,-48,92,86,16,grad(-48,86,'#ffedb7','#dc8647'));rr(-44,-46,88,80,15,grad(-46,80,lit?'#e3ffa2':'#b1e896',lit?'#65c852':'#48a879'))
 for(let i=0;i<4;i++){
 if(mask&(1<<i)){
 rr(-20,-51,40,54,3,'#80452b')
 for(let k=0;k<4;k++){
 let y=-51+k*13;rr(-18,y,36,11,2,grad(y,11,lit?'#fffb9d':'#ffe7a0',lit?'#ffbe37':'#c57a3a'))
 for(let a of [-13,13])oval(a,y+5,1.6,1.6,'#774727')
 }}
 c.rotate(Math.PI/2)
 }
 rr(-19,-20,38,40,6,'#934b22')
 for(let j=0;j<3;j++)rr(-18,-19+j*13,36,12,2,grad(-19+j*13,12,lit?'#fff99b':'#ffdf99',lit?'#ef9c23':'#d18a48'))
 for(let x of [-32,32])for(let y of [-32,27]){
  oval(x,y,8,4,'#236b4e55');orb(x,y-3,6,'#d6ff70','#63ac39');orb(x+6,y-1,4,'#cbf97e','#4ea540')
  if(x+y===-5)orb(x,y-8,3,'#fffded','#ffd937')
 }
}
function point(i,n){let y=Math.floor(i/n),pitch=382/n,z=.9+.1*y/(n-1);return [210+(i%n-(n-1)/2)*pitch*z,69+(y+.5)*pitch*.88,pitch*z/100]}
function drawBoard(canvas,g,mode,who,other,time,fx,guide){
 c=canvas.getContext('2d');c.setTransform(canvas.width/420,0,0,canvas.height/470,0,0);c.clearRect(0,0,420,470)
 let n=g.n,tr=mode?null:trace(g),p=fx?Math.min(1,(time-fx.start)/fx.ms):1
 for(let j=0;j<55;j++){let x=(j*127+time*.013)%458-19,y=(j*77)%411+46;oval(x,y,5+j%13,1.6,'#c8ffff48')}
 rr(14,73,392,350,35,'#11405d38')
 if(!mode){let [x,y,k]=point(g.end,n);rr(x-13,y-k*85,26,k*70,4,'#ffbd48')}
 for(let i=0;i<n*n;i++){
 let [x,y,k]=point(i,n)
 at(x,y,k,()=>{
 if(mode){
 rr(-48,-39,96,92,17,'#0b6b7961')
 rr(-48,-44,96,90,17,'#18929e')
 rr(-48,-48,96,87,17,grad(-48,87,'#acf7e8','#51d4d7','#2abdc5'))
 rr(-34,-43,43,5,2,'#ffffff55')
 if(g.rocks.includes(i))stone(0,0,1)
 else if(i!==g.end&&!g.keys.includes(i)){
  for(let j=0;j<3;j++)oval((i*17+j*23)%57-29,((i+19)*7+j*14)%55-29,2+j*1.7,1.6,'#d0fff775')
  if(i%4===0){oval(-22,16,11,7,'#17857966');oval(-22,13,11,7,'#82c957');oval(-13,19,6,4,'#98dc6e');orb(-24,9,4,'#fff','#ff92af')}
 }
 if(i===g.end)chest(g.mask===g.all)
 let j=g.keys.indexOf(i);if(j>=0&&!(g.mask&(1<<j))){oval(0,19,22,7,'#16657646');key(time+i*230)}
 }else{
 if(fx&&fx.tile===i)c.rotate(-Math.PI/2*Math.pow(1-p,3))
 bridgeTile(g.tiles[i],tr.path.includes(i))
 }
 if(!mode&&guide===i){c.strokeStyle='#fff';c.lineWidth=5;c.beginPath();c.arc(0,-2,38,0,Math.PI*2);c.stroke()}
 })
 }
 if(!mode){
 let a=point(g.start,n),b=point(g.end,n)
 at(b[0],b[1]-b[2]*48,.77,()=>actor(other,time,false))
 at(a[0],a[1]+a[2]*59,.79,()=>actor(who,time,true))
 }else{
 let v=point(g.pos,n)
 if(fx&&fx.route&&p<1){
 let f=p*(fx.route.length-1),i=Math.floor(f),a=point(fx.route[i],n),b=point(fx.route[i+1],n)
 v=a.map((x,j)=>x+(b[j]-x)*(f-i))
 }
 at(v[0],v[1],v[2]*1.04,()=>{oval(0,10,46,25,'#d9ffff');oval(0,7,42,23,'#95452a');oval(0,2,43,22,'#ffbf47');actor(who,time,true)})
 }
}
