// 横幅用 360 × 180 的逻辑坐标。叶片纹理只绘制一次，逐帧计算茎的弯曲和叶柄的角度。
function createBreeze(canvas) {
  const ctx = canvas.getContext('2d');
  const { sin, cos, PI } = Math;
  const palettes = [
    ['#374e47','#536b59','#889778','#ccce9f'],
    ['#3c5544','#637a4b','#a5ae72','#e2dfb0'],
    ['#6c8478','#859481','#b7c39d','#eff1d6'],
    ['#435547','#687959','#aab383','#e6e6bf'],
    ['#536058','#72836e','#a0b194','#e0e2b6']
  ];
  let seed = 140;
  function random() {
    seed = seed * 16807 % 2147483647;
    return seed / 2147483647;
  }
  // 两面叶肉分开着色，在中脉附近形成明暗折面。外沿模拟艾叶的羽状深裂。
  function makeLeaf(palette, slim) {
    const image = document.createElement('canvas');
    image.width = 432; image.height = 336;
    const pen = image.getContext('2d');
    pen.scale(4, 4); pen.translate(2, 42);
    const edge = slim ? `M0 0 Q12 -2 20 -1 Q19 -9 27 -18 L28 -15 Q32 -20 38 -22 Q32 -13 32 -6 Q45 -9 49 -19 L50 -16 Q55 -21 64 -22 Q57 -14 58 -11 L61 -12 Q55 -6 52 -5 Q70 -6 77 -10 L75 -7 Q87 -7 101 0` :
      `M0 0 Q11 -1 17 -2 Q21 -4 22 -15 L24 -14 Q23 -25 35 -32 Q33 -26 35 -23 L38 -25 Q39 -15 29 -7 C44 -8 39 -23 54 -29 L53 -25 Q59 -30 65 -30 Q59 -23 59 -18 L62 -19 Q58 -11 46 -7 Q52 -5 62 -10 Q69 -15 76 -15 L73 -12 Q81 -13 86 -11 Q81 -10 79 -7 Q89 -7 101 0`;
    const half = new Path2D(edge + ` Q56 4 0 0Z`);
    const veins = slim ? [[18,36,20],[33,60,20],[56,74,9],[70,92,3]] : [[16,33,29],[28,59,26],[40,57,18],[51,77,12],[61,81,9],[70,94,4]];
    for (const side of [1, -1]) {
      pen.save();pen.scale(side===1 ? 1 : .978, side);
      const fill = pen.createLinearGradient(37, 8, 64, -40);
      const colors = side===1 ? [palette[1],palette[2],palette[3]] : palette;
      colors.forEach((color,i)=>fill.addColorStop(i/(colors.length-1),color));
      pen.fillStyle=fill;pen.fill(half);pen.strokeStyle='#ebebc1';pen.lineWidth=.64;pen.stroke(new Path2D(edge));
      pen.clip(half);
      for (const [a,b,h] of veins) {
        pen.fillStyle='rgba(255,248,183,.41)';
        pen.beginPath();pen.moveTo(a,0);pen.quadraticCurveTo((a+b)*.5,-2,b,-h);
        pen.quadraticCurveTo((a+b)*.5,.8,a+4,0);pen.fill();
        pen.strokeStyle='#fff9c13a';pen.lineWidth=.38;
        for(let i=1;i<7;i++) {
          const t=i/7, u=a+(b-a)*t, v=-h*t*t-3*t*(1-t);
          pen.beginPath();pen.moveTo(u,v);pen.lineTo(u+3,v-7);pen.moveTo(u,v);pen.lineTo(u+11,v-1);pen.stroke();
        }
      }
      for(let i=0;i<2600;i++) {
        pen.fillStyle=i%2?'#ffe99735':'#70571021';pen.fillRect(random()*100,-32*random(),.45+random()*.72,.46);
      }
      pen.restore();
    }
    pen.fillStyle='#e4e7c1c2';pen.beginPath();pen.moveTo(0,-1.4);pen.quadraticCurveTo(49,2,101,0);pen.quadraticCurveTo(47,5,0,1.4);pen.fill();
    return image;
  }
  const leaves=palettes.map(p=>[makeLeaf(p,false),makeLeaf(p,true)]);
  // 贝塞尔茎干。每片叶子的参数依次是着生位置、朝向、长度、透视、颜色和叶型。
  const plants = [
    [[262,144,243,103,254,76,222,50], .87, 2, [[.31,-147,69,.65,3],[.53,-112,59,.75,2],[.72,-157,63,.88,2],[.78,-70,55,.72,3,1],[1,-128,41,.82,3,1]]],
    [[248,141,286,125,333,105,343,64], .96, 3, [[.24,-65,51,.88,0],[.44,6,60,.85,2],[.53,-70,55,.65,4],[.73,9,46,.98,0],[.92,-116,48,.78,3],[.98,-42,40,.91,4,1]]],
    [[236,144,253,121,293,56,280,45], 1, 0, [[.31,-126,55,.7,0],[.43,-34,74,.85,1],[.58,-141,82,.88,0],[.71,-15,68,.89,4],[.81,-151,53,.98,1],[.9,-46,53,.76,0],[1,-124,45,.96,4,1],[1,-78,40,.8,1,1]]],
    [[194,153,247,109,230,110,214,78], 1, 0, [[.31,-145,65,.87,0],[.54,-162,61,.94,4],[.62,-43,62,.82,1],[.77,-78,52,.79,0],[.92,-170,53,.97,3],[1,-123,47,.88,4]]],
    [[230,142,272,107,286,117,307,99], 1, 1, [[.3,-117,53,.85,4],[.48,-39,61,.7,1],[.69,13,65,.8,0],[.87,-91,40,.67,1,1],[1,-26,56,.79,3]]]
  ];
  // 细烟沿高度滞后于风势，边缘逐渐变淡。
  function smoke(time,strength){
    const gradient=ctx.createLinearGradient(0,0,0,52);
    gradient.addColorStop(0,'#ffffff00');gradient.addColorStop(.38,'#ffffffc8');gradient.addColorStop(1,'#fffffffa');
    for(let strand=0;strand<16;strand++) {
      ctx.beginPath();const phase=(strand-8)*.17;
      for(let i=0;i<=52;i+=2) {
        const height=i/52;
        const bend=sin(i*.145-time*2.2+phase*.6)*10+cos(i*.18-time*1.24)*5;
        const x=122+phase*1.6-height*(8+bend+phase*6-strength*.58)-sin(i*.12)*4;
        ctx.lineTo(x,51-i);
      }
      ctx.strokeStyle=strand<5?'#778799':gradient;ctx.lineWidth=strand<5?3.6:2.8;
      ctx.globalAlpha=strand<5?.065:.21;ctx.stroke();
    }
    ctx.globalAlpha=1;
  }
  let t=0, force=0, velocity=0, pointer=200, push=0, lastX, last=0, raf=0, moving=false, onScreen=true;
  function paint() {
    ctx.setTransform(canvas.width/360,0,0,canvas.height/180,0,0);
    ctx.clearRect(0,0,360,180);
    for (const [index,[stem,alpha,shade,blades]] of plants.entries()) {
      const [a,b,c,d,e,f,g,h]=stem;
      const wave=sin(t*1.43-index*.26-g*.009)*7.5+sin(t*2.6-g*.024)*2.8;
      const lean=wave+force*(.43+.72*Math.exp(-((g-pointer)**2)/6900));
      const shift=lean*(index<3?.83:.94), lift=shift*(g-a)/200+shift**2*.002;
      const u=c+shift*.09, v=e+shift*.53, w=f+lift*.32, k=g+shift, l=h+lift;
      ctx.globalAlpha=alpha;ctx.lineCap='round';
      ctx.beginPath();ctx.moveTo(a,b);ctx.bezierCurveTo(u,d,v,w,k,l);
      ctx.lineWidth=3.5;ctx.strokeStyle=palettes[shade][0];ctx.stroke();
      ctx.lineWidth=1.7;ctx.strokeStyle='#c2ccaa';ctx.stroke();
      for (const [at,angle,length,scale,color,slim=0] of blades) {
        const q=1-at;
        const x=q**3*a+3*q*q*at*u+3*q*at*at*v+at**3*k;
        const y=q**3*b+3*q*q*at*d+3*q*at*at*w+at**3*l;
        const flutter=sin(t*3.6+index+at*7)*.045+sin(t*1.9+at*4-index)*.05;
        ctx.save();ctx.translate(x,y);
        ctx.rotate(angle*PI/180+flutter+lean*(.0028+.0019*at));
        ctx.scale(length/100,scale*(1+flutter)*length/100);
        ctx.drawImage(leaves[color][slim],-2,-42,108,84);ctx.restore();
      }
    }
    smoke(t,force);
  }
  function tick(now) {
    const elapsed=Math.min(.05,(now-last)/1000);
    if(elapsed>.023) {
      last=now;t+=elapsed;
      // 阻尼弹簧让小枝在风停后自然回摆，限制最大偏转。
      velocity+=((push-force)*74-velocity*9)*elapsed;
      force=Math.min(38,Math.max(-38,force+velocity*elapsed));
      push*=Math.exp(-elapsed*2.8);paint();
    }
    raf=requestAnimationFrame(tick);
  }
  function sync() {
    cancelAnimationFrame(raf);
    if(moving && onScreen && !document.hidden) {last=performance.now();raf=requestAnimationFrame(tick);}
    else paint();
  }
  new ResizeObserver(()=>{
    const ratio=Math.min(2.5,Math.max(1.5,window.devicePixelRatio));
    canvas.width=canvas.clientWidth*ratio;canvas.height=canvas.clientHeight*ratio;paint();
  }).observe(canvas);
  new IntersectionObserver(([entry])=>{onScreen=entry.isIntersecting;sync();}).observe(canvas);
  document.addEventListener('visibilitychange',sync);
  const meadow=canvas.parentElement;
  meadow.addEventListener('pointermove',event=>{
    if(!moving)return;
    const box=canvas.getBoundingClientRect();pointer=(event.clientX-box.left)*360/box.width;
    const delta=lastX===undefined ? 2 : pointer-lastX;
    push=Math.max(-40,Math.min(40,push*.8+delta*2.1));lastX=pointer;
  });
  meadow.addEventListener('pointerleave',()=>{lastX=undefined;push=0;});
  return {
    gust(){if(moving){velocity=128;push=32;}},
    setMotion(enabled){moving=enabled;if(!enabled){t=force=velocity=push=0;}sync();}
  };
}
