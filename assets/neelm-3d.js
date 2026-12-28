import * as T from 'https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.module.js';
const stage=document.getElementById('avatarStage');
const canvas=document.createElement('canvas');canvas.style.cssText='position:absolute;inset:0;width:100%;height:100%;pointer-events:none';stage.appendChild(canvas);
try{
const renderer=new T.WebGLRenderer({canvas,alpha:true,antialias:true});renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));renderer.setClearColor(0,0);renderer.outputColorSpace=T.SRGBColorSpace;
const scene=new T.Scene(),camera=new T.PerspectiveCamera(32,1,.1,100);camera.position.set(0,1.85,8.4);camera.lookAt(0,1.85,0);
scene.add(new T.AmbientLight(0xffeee6,1.6));for(const [c,i,x,y,z] of [[0xffe4c9,2.1,3,5,5],[0x96b8ff,1.8,-4,3,-3]]){let l=new T.DirectionalLight(c,i);l.position.set(x,y,z);scene.add(l);}
const mat=c=>new T.MeshStandardMaterial({color:c,roughness:.8,side:T.DoubleSide});
const skin=mat(0xffd7bd), blush=mat(0xe9a69c), hair=mat(0xe76a29), shade=mat(0xa73b20), light=mat(0xffa34d), dress=mat(0xfff4e7), gold=mat(0xdca54b), ink=mat(0x60312c), iris=mat(0x9d6242), pupil=mat(0x36242b), sclera=mat(0xfff8ed);
function group(p,x=0,y=0,z=0){let g=new T.Group();p.add(g);g.position.set(x,y,z);return g}
function mesh(p,geo,m,x=0,y=0,z=0){let o=new T.Mesh(geo,m);p.add(o);o.position.set(x,y,z);return o}
function oval(p,m,x,y,z,a,b,c){let o=mesh(p,new T.SphereGeometry(1,32,24),m,x,y,z);o.scale.set(a,b,c);return o}
function line(p,m,pts,r){return mesh(p,new T.TubeGeometry(new T.CatmullRomCurve3(pts.map(v=>new T.Vector3(...v))),32,r,8,false),m)}
// Swept, tapered locks: curved surfaces rather than spherical hair pieces.
function lock(p,m,pts,width,depth){let curve=new T.CatmullRomCurve3(pts.map(v=>new T.Vector3(...v))),pos=[],idx=[];for(let i=0;i<=24;i++){let t=i/24,c=curve.getPoint(t),w=width*Math.pow(Math.sin(Math.PI*(.12+.88*t)),.7)+.001;for(let j=0;j<12;j++){let a=j*Math.PI*2/12;pos.push(c.x+w*Math.cos(a),c.y,c.z+depth*(w/width)*Math.sin(a));}}for(let i=0;i<24;i++)for(let j=0;j<12;j++){let a=i*12+j,b=i*12+(j+1)%12;idx.push(a,b,a+12,b,b+12,a+12);}let g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(pos,3));g.setIndex(idx);g.computeVertexNormals();return mesh(p,g,m);}
const root=group(scene),body=group(root,0,1.15,0),head=group(body,0,1.23,0);
oval(body,skin,0,1.05,0,.16,.26,.15);
oval(body,dress,0,.59,0,.43,.53,.23);
let skirt=mesh(body,new T.CylinderGeometry(.34,.73,.93,48),dress,0,-.05,0);skirt.scale.z=.7;
let hem=mesh(body,new T.CylinderGeometry(.72,.74,.035,48),gold,0,-.51,0);hem.scale.z=.7;
line(body,gold,[[-.19,1.03,.12],[0,.86,.24],[.19,1.03,.12]],.014);
let faceGeo=new T.SphereGeometry(1,48,36);
let fp=faceGeo.attributes.position;
for(let i=0;i<fp.count;i++){let x=fp.getX(i),y=fp.getY(i),z=fp.getZ(i);let jaw=y<0?1+.29*y:1;fp.setXYZ(i,x*.35*jaw,.34+y*.44,z*.29*(y<-.5?1+.12*(y+.5):1));}
faceGeo.computeVertexNormals();mesh(head,faceGeo,skin);
oval(head,hair,0,.65,-.06,.39,.26,.33);
oval(head,shade,0,.31,-.22,.37,.47,.2);
for(let i=0;i<9;i++){let x=(i-4)*.083;lock(head,i%3===0?shade:hair,[[x,.56,-.25],[x*1.15,.15,-.31],[x*1.2,-.37,-.31],[x*1.3,-.73,-.24]],.11,.11);}
for(let i=0;i<7;i++){let x=(i-3)*.095;lock(head,i%3===0?light:hair,[[x-.07,.78,.12],[x,.67,.27],[x+.06,.55,.29],[x+.10,.48+(i%2)*.035,.27]],.105,.055);}
for(let s of [-1,1]){oval(head,skin,s*.34,.28,0,.075,.12,.07);for(let i=0;i<3;i++){let x=s*(.31+i*.035);lock(head,i===2?shade:hair,[[x,.61,.12],[x+s*.05,.31,.14],[x+s*.04,.02,.12],[x+s*.08,-.26-i*.08,.07]],.07,.07);}}
let eyes=[];for(let s of [-1,1]){let e=group(head,s*.15,.35,.275);eyes.push(e);oval(e,sclera,0,0,0,.116,.068,.026);oval(e,iris,0,0,.025,.053,.064,.018);oval(e,pupil,0,0,.041,.024,.045,.012);oval(e,sclera,-.018,.028,.052,.014,.014,.007);line(e,ink,[[-.11,.01,.012],[-.06,.065,.015],[.035,.069,.015],[.11,.025,.01]],.012);line(head,shade,[[s*.06,.47,.28],[s*.15,.49,.27],[s*.24,.46,.23]],.012);oval(head,blush,s*.23,.23,.22,.055,.022,.012);}
oval(head,skin,0,.25,.29,.036,.049,.042);line(head,ink,[[-.06,.14,.27],[0,.13,.285],[.06,.14,.27]],.008);
function star(p,x,y,z,r){let sh=new T.Shape();for(let i=0;i<10;i++){let a=Math.PI/2+i*Math.PI/5,k=i%2?r*.42:r;let u=Math.cos(a)*k,v=Math.sin(a)*k;i?sh.lineTo(u,v):sh.moveTo(u,v);}sh.closePath();return mesh(p,new T.ExtrudeGeometry(sh,{depth:.018,bevelEnabled:true,bevelThickness:.005,bevelSize:.005,bevelSegments:2}),gold,x,y,z);}
star(head,.29,.59,.23,.08);
// Costume seams and waist trim.
for(let side of [-1,1]){
 line(body,gold,[[side*.27,.92,.15],[side*.29,.72,.19],[side*.25,.48,.20],[side*.22,.31,.18]],.009);
}
let belt=mesh(body,new T.CylinderGeometry(.345,.355,.055,48),gold,0,.23,0);belt.scale.z=.68;
star(body,0,.85,.255,.045);
let arms=[];for(let s of [-1,1]){let a=group(body,s*.39,.89,0);arms.push(a);a.rotation.z=s*.12;oval(a,dress,0,-.08,0,.16,.18,.16);oval(a,skin,0,-.33,0,.105,.29,.105);let e=group(a,0,-.54,0);e.rotation.x=-.12;oval(e,skin,0,-.22,0,.085,.25,.085);oval(e,skin,0,-.44,.01,.09,.14,.06);}
function resize(){let w=stage.clientWidth,h=stage.clientHeight;if(!w||!h)return;renderer.setSize(w,h,false);camera.aspect=w/h;camera.updateProjectionMatrix();root.scale.setScalar(Math.min(1,w/h*1.45));}
resize();window.addEventListener('resize',resize);document.getElementById('conceptAvatar').style.display='none';
let view=window.neelmView||{yaw:0,pitch:0};window.addEventListener('neelm-view',e=>view=e.detail);
let clock=new T.Clock();function frame(){requestAnimationFrame(frame);let t=clock.getElapsedTime();body.position.y=1.15+.012*Math.sin(t*1.4);body.rotation.z=.015*Math.sin(t*.8);head.rotation.y=.10*Math.sin(t*.42);head.rotation.x=.025*Math.sin(t*.7);arms.forEach((a,i)=>a.rotation.x=.025*Math.sin(t*.8+i));eyes.forEach(e=>e.scale.y=(t%6.7)>6.53?.08:1);root.rotation.y=-(view.yaw||0)*Math.PI/180;root.rotation.x=(view.pitch||0)*Math.PI/180;renderer.render(scene,camera);}frame();
}catch(e){canvas.remove();console.warn('3D unavailable',e);}
