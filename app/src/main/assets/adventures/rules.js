'use strict';
const TOTAL=1500,dirs=[[0,-1],[1,0],[0,1],[-1,0]],rot=v=>((v<<1)&15)|(v>>3);
function next(i,d,n){
 let x=i%n+dirs[d][0],y=Math.floor(i/n)+dirs[d][1];
 return x<0||y<0||x>=n||y>=n?-1:y*n+x
}
function rng(seed){return n=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return Math.floor(seed/4294967296*n)}}
function turns(a,b){for(let i=0;i<4;i++,a=rot(a))if(a===b)return i;return 0}
function trace(g){
 let i=g.start,d=2,path=[]
 while(i>=0&&!path.includes(i)&&(g.tiles[i]&(1<<d))){
  path.push(i);let other=g.tiles[i]^(1<<d)
  if(i===g.end&&other===1)return {path,win:true}
  let out=31-Math.clz32(other);i=next(i,out,g.n);d=(out+2)%4
 }
 return {path,win:false}
}
function rescue(level){
 let r=rng(Math.imul(level,317531)),n=level<15?4:level<120?5:6
 for(let attempt=0;attempt<200;attempt++){
 let start=n*(n-1)+r(n),end=r(n),path=[start],i=start
 while(i!==end){
 let adj=dirs.map((_,d)=>next(i,d,n)).filter(j=>j>=0&&!path.includes(j))
 if(!adj.length)break
 i=adj[r(adj.length)];path.push(i)
 }
 if(i!==end||path.length<n+1+Math.min(n,Math.floor(level/20)))continue
 let target=Array.from({length:n*n},()=>[3,6,12,9,5,10][r(6)])
 path.forEach((v,k)=>{let from=k?dirs.findIndex((_,d)=>next(v,d,n)===path[k-1]):2,to=k===path.length-1?0:dirs.findIndex((_,d)=>next(v,d,n)===path[k+1]);target[v]=(1<<from)|(1<<to)})
 let tiles=target.slice(),par=0
 path.forEach((v,k)=>{let t=level===1?(k===1||k===path.length-2?3:0):r(4);while(t--)tiles[v]=rot(tiles[v]);par+=turns(tiles[v],target[v])})
 let g={n,start,end,tiles,target,path,par}
 if(!trace(g).win&&par>=2)return g
 }
 throw Error('bridge '+level)
}
function slide(g,pos,mask,d){
 let route=[]
 while(true){let j=next(pos,d,g.n);if(j<0||g.rocks.includes(j))break
 pos=j;route.push(j);let k=g.keys.indexOf(j);if(k>=0)mask|=1<<k
 if(j===g.end&&mask===g.all)break
 }
 return {pos,mask,route,win:pos===g.end&&mask===g.all}
}
function solve(g,start=g.start,bits=0){
 let q=[[start,bits,[]]],seen=new Set([bits*64+start])
 for(let k=0;k<q.length;k++){
 let [p,m,a]=q[k]
 for(let d=0;d<4;d++){
 let s=slide(g,p,m,d),id=s.mask*64+s.pos
 if(s.win)return a.concat(d)
 if(!seen.has(id)){seen.add(id);q.push([s.pos,s.mask,a.concat(d)])}
 }
 }
 return null
}
function island(level){
 let r=rng(Math.imul(level,1531361)),n=level<15?5:level<100?6:7
 for(let attempt=0;attempt<1500;attempt++){
 let free=Array.from({length:n*n},(_,i)=>i),take=()=>free.splice(r(free.length),1)[0]
 let start=take(),end=take(),keys=Array.from({length:level<5?2:level<200?3:4},take)
 let rocks=Array.from({length:Math.floor(n*n*.23)},take)
 let g={n,start,end,keys,rocks,all:(1<<keys.length)-1}
 let a=solve(g);if(a&&a.length>=Math.min(12,3+Math.floor(level/25))&&(level>5||a.length<8)){g.par=a.length;return g}
 }
 throw Error('lagoon '+level)
}
if(typeof module!=='undefined')module.exports={TOTAL,rot,trace,turns,rescue,slide,solve,island}
