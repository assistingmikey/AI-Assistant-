import * as T from 'https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.module.js';
const stage=document.getElementById('avatarStage');
const canvas=document.createElement('canvas');canvas.id='neelm3d';canvas.style.cssText='position:absolute;inset:0;width:100%;height:100%;pointer-events:none';stage.appendChild(canvas);
try{
const renderer=new T.WebGLRenderer({canvas,alpha:true,antialias:true});renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));renderer.setClearColor(0,0);renderer.outputColorSpace=T.SRGBColorSpace;
const scene=new T.Scene(),camera=new T.PerspectiveCamera(32,1,.1,100);camera.position.set(0,2.1,8.5);camera.lookAt(0,2.05,0);
scene.add(new T.AmbientLight(0xffe9df,1.8));let light=new T.DirectionalLight(0xffe1bd,2.4);light.position.set(3,6,5);scene.add(light);let rim=new T.DirectionalLight(0x91baff,1.8);rim.position.set(-4,3,-3);scene.add(rim);
const mat=c=>new T.MeshStandardMaterial({color:c,roughness:.65});
const skin=mat(0xffd8bd),hair=mat(0xe96b29),dark=mat(0x9f361b),white=mat(0xfff8eb),gold=mat(0xdab879),eye=mat(0x593b38),iris=mat(0x866052);
function group(parent,x=0,y=0,z=0){let g=new T.Group();parent.add(g);g.position.set(x,y,z);return g}
function mesh(p,geo,m,x,y,z){let o=new T.Mesh(geo,m);p.add(o);o.position.set(x,y,z);return o}
function oval(p,m,x,y,z,a,b,c){let o=mesh(p,new T.SphereGeometry(1,24,18),m,x,y,z);o.scale.set(a,b,c);return o}
function tube(p,m,pts,r){return mesh(p,new T.TubeGeometry(new T.CatmullRomCurve3(pts.map(v=>new T.Vector3(...v))),24,r,10,false),m,0,0,0)}
const root=group(scene),body=group(root,0,1.3,0),head=group(body,0,1.28,0);
oval(body,skin,0,1.13,0,.19,.28,.17);
oval(body,white,0,.67,0,.48,.57,.25);
mesh(body,new T.CylinderGeometry(.39,.79,.94,40),white,0,.03,0).scale.z=.68;
oval(head,skin,0,.38,.02,.37,.46,.32);
oval(head,hair,0,.68,-.07,.43,.34,.38);
const back=group(head,0,.45,-.23);
oval(back,hair,0,-.35,-.04,.44,.78,.22);
for(let i=0;i<7;i++){let x=(i-3)*.115;oval(back,i%2?hair:dark,x,-.66,-.05,.105,.42,.15)}
for(let i=0;i<5;i++){let x=(i-2)*.15;let lock=oval(head,hair,x,.65,.27,.14,.25,.12);lock.rotation.z=-.4}
for(let s of [-1,1]){oval(head,hair,s*.36,.25,.03,.12,.43,.18);oval(head,skin,s*.37,.31,0,.09,.13,.09)}
let eyes=[];
for(let s of [-1,1]){let e=group(head,s*.16,.39,.325);eyes.push(e);oval(e,white,0,0,0,.125,.073,.035);oval(e,iris,0,0,.032,.058,.068,.025);oval(e,eye,0,0,.052,.026,.044,.012);oval(e,white,.017,.026,.064,.016,.016,.008);tube(head,eye,[[s*.06,.49,.33],[s*.16,.52,.32],[s*.27,.49,.27]],.012)}
oval(head,skin,0,.28,.35,.052,.065,.06);tube(head,mat(0xad645b),[[-.09,.16,.31],[0,.14,.34],[.09,.16,.31]],.012);
// Layered fringe and a five-point hair ornament
function starShape(radius){let sh=new T.Shape();for(let i=0;i<10;i++){let a=Math.PI/2+i*Math.PI/5,r=i%2?radius*.42:radius;let x=Math.cos(a)*r,y=Math.sin(a)*r;i?sh.lineTo(x,y):sh.moveTo(x,y);}sh.closePath();return new T.ExtrudeGeometry(sh,{depth:.025,bevelEnabled:true,bevelThickness:.008,bevelSize:.008,bevelSegments:2});}
let star=mesh(head,starShape(.095),gold,.32,.65,.34);
for(let side of [-1,1]){
 for(let i=0;i<3;i++){let lock=oval(head,i===1?dark:hair,side*(.34+i*.025),.12-i*.12,.04-i*.04,.075,.32,.12);lock.rotation.z=side*(.12+i*.07);}
}

let arms=[];
for(let s of [-1,1]){let a=group(body,s*.43,.98,0);arms.push(a);a.rotation.z=s*.14;oval(a,skin,0,-.29,0,.13,.34,.13);let elbow=group(a,0,-.53,0);elbow.rotation.x=-.12;oval(elbow,skin,0,-.24,0,.105,.28,.11);oval(elbow,skin,0,-.49,.015,.12,.17,.075);}
tube(body,gold,[[-.18,1.1,.14],[0,.9,.26],[.18,1.1,.14]],.015);
function resize(){let w=stage.clientWidth,h=stage.clientHeight;if(!w||!h)return;renderer.setSize(w,h,false);camera.aspect=w/h;camera.updateProjectionMatrix();root.scale.setScalar(Math.min(1,w/h*1.45));root.position.y=0;}
resize();window.addEventListener('resize',resize);
document.getElementById('conceptAvatar').style.display='none';
let viewYaw=0,viewPitch=0;
window.addEventListener('neelm-view',e=>{viewYaw=e.detail.yaw;viewPitch=e.detail.pitch;});
if(window.neelmView){viewYaw=window.neelmView.yaw;viewPitch=window.neelmView.pitch;}
let clock=new T.Clock();function frame(){requestAnimationFrame(frame);let t=clock.getElapsedTime();body.rotation.z=.025*Math.sin(t*.8);body.position.y=1.3+.012*Math.sin(t*1.4);head.rotation.y=.28*Math.sin(t*.42);head.rotation.x=.04*Math.sin(t*.7);back.rotation.z=.035*Math.sin(t*.9);arms.forEach((a,i)=>{a.rotation.x=.035*Math.sin(t*.8+i);});let blink=(t%6.7)>6.53;eyes.forEach(e=>e.scale.y=blink?.08:1);root.rotation.y=-viewYaw*Math.PI/180;root.rotation.x=viewPitch*Math.PI/180;renderer.render(scene,camera);}frame();
}catch(e){canvas.remove();document.getElementById('conceptAvatar').style.display='block';console.warn('3D unavailable',e);}
