// Head, neck and shoulder portrait. All coordinates use the 880 × 840 design plane.
(() => {
  'use strict';
  const root = document.querySelector('.stage');
  const surface = document.querySelector('#body3d');
  const overlay = document.querySelector('#channels').getContext('2d');
  const halo = document.querySelector('#halo').getContext('2d');
  const embers = document.querySelector('#embers').getContext('2d');
  const motion = document.querySelector('#motion');
  const reduce = matchMedia('(prefers-reduced-motion: reduce)');
  const tau = Math.PI * 2;
  const scale = 116, originX = 426, originY = 1108;
  let seed = 1407;
  function random() {
    seed = (Math.imul(1664525, seed) + 1013904223) >>> 0;
    return seed / 4294967296;
  }
  const dust = Array.from({ length: 230 }, () => ({
    x: random(), y: random(), phase: random() * tau, r: .4 + 1.25 * random() ** 3,
    speed: .002 + random() * .009,
  }));

  function glow(c, x, y, r, color, strength) {
    const grad = c.createRadialGradient(x, y, 0, x, y, r);
    grad.addColorStop(0, `rgba(${color},${strength})`);
    grad.addColorStop(.28, `rgba(${color},${strength * .46})`);
    grad.addColorStop(1, `rgba(${color},0)`);
    c.fillStyle = grad;
    c.fillRect(x - r, y - r, r * 2, r * 2);
  }
  function circle(c, x, y, r, color, width = 0, start = 0, end = tau) {
    c.beginPath();
    c.arc(x, y, r, start, end);
    if (width) {
      c.lineWidth = width;
      c.strokeStyle = color;
      c.stroke();
    } else {
      c.fillStyle = color;
      c.fill();
    }
  }
  function stroke(c, points, color, width) {
    c.beginPath();
    for (const point of points) c.lineTo(point[0], point[1]);
    c.lineWidth = width;
    c.strokeStyle = color;
    c.stroke();
  }
  function drawHalo() {
    const c = halo;
    c.setTransform(2, 0, 0, 2, 0, 0);
    c.clearRect(0, 0, 880, 840);
    c.save();
    c.translate(440, 387);
    glow(c, 0, -70, 364, '54,161,136', .28);
    glow(c, 80, -116, 216, '225,173,84', .13);
    circle(c, 0, 0, 308, '#ceb47947', .8);
    circle(c, 0, 0, 296, '#e6c38781', .78);
    circle(c, 0, 0, 259, '#8cc9ae4d', .7);
    circle(c, 0, 0, 202, '#a5c6a228', .65);
    c.setLineDash([1.3, 6.5]);
    circle(c, 0, 0, 248, '#bedabaa1', 1);
    c.setLineDash([]);
    for (let i = 0; i < 240; i++) {
      const major = i % 10 === 0;
      const len = major ? 14 : i % 5 === 0 ? 8 : 4.2;
      stroke(c, [[0, -289], [0, -289 + len]], major ? '#fde2a8a1' : '#f2d59261', major ? 1.1 : .7);
      if (i % 30 === 0) {
        circle(c, 0, 296, 3.2, '#f6da9d');
        glow(c, 0, 296, 16, '255,185,77', .56);
      }
      c.rotate(tau / 240);
    }
    for (const start of [.14, .66, 1.14, 1.66]) {
      circle(c, 0, 0, 308, '#ffe3a974', 1.4, Math.PI * start, Math.PI * (start + .19));
    }
    // Leave the callout lettering clear where it passes over a ring.
    c.globalCompositeOperation='destination-out';
    for (const [x,y] of [[-182,-149],[-218,13],[222,-32]]) {
      c.save();
      c.translate(x,y);
      c.scale(1.75,1);
      glow(c,0,0,30,'0,0,0',1);
      c.restore();
    }
    c.restore();
  }

  // Subdivide the control mesh once with shared edge points. Smooth normals are
  // averaged in object space and used by both the shaded shell and its dust.
  function geometry(data) {
    const decode = str => new Uint16Array(Uint8Array.from(atob(str), v => v.charCodeAt(0)).buffer);
    const xyz = decode(data[0]);
    const indices = decode(data[1]);
    const points = [], quads = [], faces = [], edges = new Map();
    const add = (a, b) => [a[0]+b[0], a[1]+b[1], a[2]+b[2]];
    const mix = (a, b, t) => a.map((v, j) => v*(1-t) + b[j]*t);
    const cross = (a, b) => [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]];
    for (let i = 0; i < xyz.length; i += 3) {
      points.push([xyz[i]/6000-5, xyz[i+1]/6000, xyz[i+2]/6000-5]);
    }
    const originalCount = points.length;
    const neighbours = points.map(() => new Set());
    for (let i = 0; i < indices.length; i += 4) {
      const ids = [...indices.subarray(i, i+4)];
      const center = mix(mix(points[ids[0]],points[ids[1]],.5),mix(points[ids[2]],points[ids[3]],.5),.5);
      const facePoint = points.push(center)-1;
      const mids = ids.map((a, j) => {
        const b = ids[(j+1)%4];
        neighbours[a].add(b); neighbours[b].add(a);
        const key = Math.min(a,b)*originalCount + Math.max(a,b);
        if (edges.has(key)) {
          const { index, other } = edges.get(key);
          points[index] = mix(points[index],mix(other,center,.5),.5);
          return index;
        }
        const index = points.push(mix(points[a], points[b], .5))-1;
        edges.set(key, { index, other: center });
        return index;
      });
      ids.forEach((p, j) => quads.push([p, mids[j], facePoint, mids[(j+3)%4]]));
    }
    const original = points.slice(0,originalCount);
    neighbours.forEach((ns, i) => {
      let sum = [0,0,0];
      for (const id of ns) sum = add(sum, original[id]);
      points[i] = mix(original[i], sum.map(v => v/ns.size), .38);
    });
    const normals = points.map(() => [0,0,0]);
    const visible = [];
    for (const [a,b,c,d] of quads) {
      for (const tri of [[a,b,c],[a,c,d]]) {
        const [v0,v1,v2] = tri.map(i => points[i]);
        const n = cross(v1.map((v,i)=>v-v0[i]), v2.map((v,i)=>v-v0[i]));
        const area = .5 * Math.hypot(...n);
        if (area < 1e-9) continue;
        for (const id of tri) normals[id] = add(normals[id],n);
        if (n[2] < -.48 * area || Math.max(v0[1],v1[1],v2[1]) < 2.97) continue;
        faces.push(...tri);
        visible.push({ tri, area });
      }
    }
    normals.forEach(n => {
      const len = Math.hypot(...n) || 1;
      for (let i=0;i<3;i++) n[i] /= len;
    });
    const vertices = new Float32Array(points.length*7);
    points.forEach((p,i) => vertices.set([...p,...normals[i],0],i*7));
    // Scatter with uniform surface density, independent of local tessellation.
    const sparks = [];
    for (const {tri:[a,b,c],area} of visible) {
      const count = Math.floor(area * 3150 + random());
      for (let i=0;i<count;i++) {
        const u = Math.sqrt(random()), v = random(), r = random()**3;
        const A = 1-u, B = u*(1-v), C = u*v;
        for (let k=0;k<6;k++) {
          sparks.push(A*vertices[7*a+k]+B*vertices[7*b+k]+C*vertices[7*c+k]);
        }
        sparks.push(r);
      }
    }
    return { vertices, indices: new Uint16Array(faces), sparks: new Float32Array(sparks), points, visible };
  }

  const vertexShader = `#version 300 es
    precision highp float;
    layout(location=0) in vec3 aPos;
    layout(location=1) in vec3 aNormal;
    layout(location=2) in float seed;
    uniform vec4 camera;
    uniform float pixelScale;
    out vec3 N;
    out vec3 pos;
    out float noiseSeed;
    vec3 turn(vec3 p) {
      vec3 v=vec3(p.x*camera.x+p.z*camera.y,p.y,p.z*camera.x-p.x*camera.y);
      return vec3(v.x,v.y*camera.z-v.z*camera.w,v.z*camera.z+v.y*camera.w);
    }
    void main(){
      pos=aPos;
      N=turn(aNormal);
      vec3 p=turn(aPos-vec3(0.,6.,0.))+vec3(0.,6.,0.);
      gl_Position = vec4((p.x*116.-14.)/440., (p.y*116.-688.)/420., -p.z*.2, 1.);
      gl_PointSize = max(1.,pixelScale*(.58+seed*1.1));
      noiseSeed=seed;
    }`;
  const fragmentShader = `#version 300 es
    precision highp float;
    in vec3 N;
    in vec3 pos;
    in float noiseSeed;
    uniform float time;
    uniform bool dots;
    out vec4 color;
    float grid(float v){
      float d = abs(fract(v+.5)-.5)/max(.001,fwidth(v));
      return (1.-smoothstep(.05,.79,d))*(1.-smoothstep(.28,.63,fwidth(v)));
    }
    void main(){
      vec3 n=normalize(N);
      float side=1.-abs(n.z);
      float wrap = .5 + .5 * dot(n,normalize(vec3(.6,.68,.25)));
      float rim = pow(side,2.1);
      float sheen = pow(max(0.,dot(n,normalize(vec3(.82,.58,.16)))),5.);
      float face = smoothstep(.18,1.45,pos.x)*smoothstep(6.,7.,pos.y);
      float neck = exp(-1.6*length((pos.xy-vec2(-.23,5.88))*vec2(1.4,1.)));
      float gold = clamp(.07 + face*.88 + rim*.55 + sheen*.8 + neck*.8,0.,1.);
      vec3 jade = vec3(.25,.84,.72);
      vec3 amber = vec3(1.,.72,.32);
      vec3 tint = mix(jade,amber,gold);
      if (dots){
        float d = length(gl_PointCoord-.5);
        float pulse = .76+.24*sin(time*1.75+noiseSeed*187.);
        vec3 dust = mix(tint,vec3(1.,.84,.47),smoothstep(.44,.85,noiseSeed));
        float a = (.24+noiseSeed*1.08)*(.3+.64*wrap+rim*.9+sheen*.8+neck*.68);
        color=vec4(dust, (1.-smoothstep(.22,.51,d))*pulse*a);
      } else {
        float u = pos.y*23.+pos.z*4.1+sin(pos.x*3.)*1.06+sin(pos.y*5.+pos.z)*.28;
        float v = pos.x*19.-pos.z*9.+sin(pos.y*2.8)*1.4;
        float fiber = grid(u)*.65 + grid(v)*.41;
        float tracer = .5+.5*cos(pos.y*19.+pos.x*3.+time*.85);
        vec3 shade = vec3(.012,.097,.085) + mix(vec3(.021,.20,.172),vec3(.55,.33,.09),gold)*pow(wrap,2.6);
        shade += tint*(.60*rim+.3*sheen+.1*neck);
        shade += tint*fiber*(.14+rim*.66+wrap*wrap*.42+neck*.5)*(.74+.26*tracer);
        color=vec4(shade,1.);
      }
    }`;

  function renderer(gl, model) {
    function compile(kind, source) {
      const s = gl.createShader(kind);
      gl.shaderSource(s, source);
      gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(s));
      return s;
    }
    const program = gl.createProgram();
    gl.attachShader(program, compile(gl.VERTEX_SHADER, vertexShader));
    gl.attachShader(program, compile(gl.FRAGMENT_SHADER, fragmentShader));
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(program));
    gl.useProgram(program);
    const uniform = name => gl.getUniformLocation(program, name);
    const camera = uniform('camera'), tick = uniform('time'), dots = uniform('dots'), density = uniform('pixelScale');
    function vertexArray(array) {
      const vao = gl.createVertexArray();
      gl.bindVertexArray(vao);
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
      gl.bufferData(gl.ARRAY_BUFFER, array, gl.STATIC_DRAW);
      for (let i=0;i<3;i++) {
        gl.enableVertexAttribArray(i);
        gl.vertexAttribPointer(i, i===2 ? 1 : 3, gl.FLOAT, false, 28, i*12);
      }
      return vao;
    }
    const mesh = vertexArray(model.vertices);
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, model.indices, gl.STATIC_DRAW);
    const sparkles = vertexArray(model.sparks);
    gl.enable(gl.DEPTH_TEST);
    gl.depthFunc(gl.LEQUAL);
    gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE, gl.ONE, gl.ONE);
    return (angle, time) => {
      gl.viewport(0,0,gl.drawingBufferWidth,gl.drawingBufferHeight);
      gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
      gl.uniform4fv(camera,angle);
      gl.uniform1f(tick,time);
      gl.uniform1f(density,surface.width/880);
      gl.uniform1i(dots,0);
      gl.bindVertexArray(mesh);
      gl.enable(gl.POLYGON_OFFSET_FILL);
      gl.polygonOffset(1.3,2);
      gl.drawElements(gl.TRIANGLES,model.indices.length,gl.UNSIGNED_SHORT,0);
      gl.disable(gl.POLYGON_OFFSET_FILL);
      gl.uniform1i(dots,1);
      gl.bindVertexArray(sparkles);
      gl.enable(gl.BLEND);
      gl.depthMask(false);
      gl.drawArrays(gl.POINTS,0,model.sparks.length/7);
      gl.depthMask(true);
      gl.disable(gl.BLEND);
    };
  }
  // Decorative light trails. The coordinates are illustrative, not clinical data.
  // The paths are defined in a neutral view and lifted onto the visible mesh.
  function buildTrails(model) {
    const paths = [
      [[.32,8.36],[-.10,8.15],[-.35,7.8],[-.41,7.31],[-.35,6.88],[-.26,6.56],[-.23,6.14],[-.3,5.83],[-.385,5.43],[-.41,5.04],[-.397,4.67],[-.36,4.25],[-.31,3.77],[-.29,3.30]],
      [[.63,8.32],[.32,8.17],[.02,7.83],[-.12,7.37],[-.12,6.97],[-.055,6.62],[.04,6.25],[.08,5.97],[.02,5.61],[-.02,5.17],[-.012,4.76],[.034,4.28],[.12,3.7],[.14,3.35]],
      [[.71,8.33],[.58,8.04],[.36,7.74],[.21,7.37],[.14,6.99],[.19,6.57],[.30,6.2],[.44,5.92],[.69,5.70],[1.10,5.55],[1.51,5.32],[1.83,4.91],[2.05,4.43],[2.43,4.0],[2.64,3.66]],
      [[-.40,6.65],[-.40,6.32],[-.47,5.96],[-.57,5.69],[-.66,5.37],[-.71,4.91],[-.70,4.42],[-.63,3.96],[-.57,3.48]],
      [[.34,6.85],[.295,6.57],[.315,6.21],[.445,5.88],[1.02,5.72],[1.38,5.62],[1.70,5.39],[2.01,5.00],[2.34,4.42],[2.61,4.09]],
      [[-.3,5.83],[-.74,5.67],[-1.09,5.55],[-1.46,5.36],[-1.78,5.05],[-2.01,4.53],[-2.28,4.13],[-2.48,3.71]],
      [[-.47,5.95],[-.85,5.74],[-1.28,5.6],[-1.61,5.41],[-1.91,5.04],[-2.13,4.5],[-2.37,4.04]],
      [[-.055,6.62],[.11,6.03],[.34,5.58],[.44,5.15],[.41,4.69],[.38,4.12],[.42,3.45]],
      [[.22,7.96],[.53,7.95],[.98,7.73],[1.20,7.53],[1.28,7.29]],
      [[.77,7.12],[.92,6.89],[1.17,6.81],[1.30,6.66]],
      [[1.13,6.14],[.87,6.28],[.66,6.51],[.61,6.75],[.75,6.94]],
      [[.245,6.57],[.315,6.07],[.485,5.81],[.93,5.42],[1.24,5.23],[1.53,4.95],[1.79,4.37],[2.15,3.87]],
    ];
    // Small spatial hash: only test triangles near the sample.
    const cells = new Map();
    const slot = (x,y) => Math.floor(x*10)+128*Math.floor(y*10);
    for (const { tri } of model.visible) {
      const pts = tri.map(i=>model.points[i]);
      const x = pts.map(p=>p[0]), y = pts.map(p=>p[1]);
      for(let i=Math.floor(Math.min(...x)*10); i<=Math.floor(Math.max(...x)*10); i++) {
        for(let j=Math.floor(Math.min(...y)*10); j<=Math.floor(Math.max(...y)*10); j++) {
          const key=i+128*j;
          if (!cells.has(key)) cells.set(key,[]);
          cells.get(key).push(pts);
        }
      }
    }
    function depth(x,y) {
      let z = -Infinity;
      for (const [a,b,c] of cells.get(slot(x,y))||[]) {
        const u=b[0]-a[0], v=b[1]-a[1], r=c[0]-a[0], s=c[1]-a[1];
        const determinant=u*s-v*r;
        if (determinant<=0) continue;
        const i=((x-a[0])*s-(y-a[1])*r)/determinant;
        const j=((y-a[1])*u-(x-a[0])*v)/determinant;
        if (i>=0 && j>=0 && i+j<=1) z=Math.max(z,a[2]+(b[2]-a[2])*i+(c[2]-a[2])*j);
      }
      return z;
    }
    const segments = 12;
    return paths.map(path => {
      const samples = [];
      for (let i=0;i<path.length-1;i++) {
        const a=path[Math.max(0,i-1)],b=path[i],c=path[i+1],d=path[Math.min(i+2,path.length-1)];
        for (let k=0;k<segments;k++) {
          const t=k/segments;
          const [x,y] = b.map((val,j) => val+.5*t*((c[j]-a[j])+t*((2*a[j]-5*val+4*c[j]-d[j])+t*(3*val-a[j]-3*c[j]+d[j]))));
          const z=depth(x,y);
          samples.push([x,y,Number.isFinite(z)?z:(samples.at(-1)?.[2]||0)]);
        }
      }
      return samples;
    });
  }

  const labels = [
    { anchor: [1,5], end: [302,238], elbow: [330,238] },
    { anchor: [0,7], end: [264,400], elbow: [300,400] },
    { anchor: [2,9], end: [620,355], elbow: [598,355] },
  ];
  function drawTrails(trails, angle, time) {
    const [co,si,ct,st] = angle;
    const c = overlay;
    c.clearRect(0,0,880,840);
    const project = ([x,y,z]) => [originX + scale*(x*co+z*si),originY-scale*(6+(y-6)*ct-(z*co-x*si)*st)];
    const paths = trails.map(p=>p.map(project));
    c.lineJoin='round';
    c.globalCompositeOperation='lighter';
    paths.forEach((p,i) => {
      const major = i===0 || i===2 || i===5;
      const light = i < 8;
      stroke(c,p,major ? '#ff990b33' : '#f9a42c19',major ? 6 : 3);
      stroke(c,p,major ? '#ffcc70e0' : light ? '#ffc75aa4' : '#ffe08563',major ? 1.5 : .84);
      if (i===0) stroke(c,p,'#fff6bc',.7);
      for(let k=12;k<p.length-4;k+=12) {
        const [x,y]=p[k];
        const brightness = .73+.22*Math.sin(k*.92+i+time*1.6);
        const r = major ? 2.7 : light ? 1.8 : 1.18;
        if (light) glow(c,x,y,r*5,'255,147,19',brightness*.74);
        circle(c,x,y,r,`rgba(255,220,127,${brightness})`);
      }
      const j = Math.floor(((time*.104+i*.32)%1)*p.length);
      const [x,y]=p[j];
      glow(c,x,y,major ? 22 : 11,'255,148,34',.56);
      circle(c,x,y,major ? 2 : 1.25,'#ffefa0');
    });
    for (const {anchor:[i,k],end,elbow} of labels) {
      const [x,y]=paths[i][k*12];
      const pulse = .5+.5*Math.cos(1.9*time+i*1.8);
      const r=i===0?1.2:1;
      stroke(c,[[x,y],elbow,end],'#f6d08abc',.9);
      circle(c,...end,1.9,'#f2d18d');
      glow(c,x,y,66*r,'255,128,13',.35+.18*pulse);
      glow(c,x,y,19*r,'255,162,22',.85);
      circle(c,x,y,(12+pulse*2)*r,'#ffcb6dbc',.85);
      circle(c,x,y,(18+pulse*4)*r,'#ffb54565',.75);
      circle(c,x,y,5.7*r,'#fff0ad');
      circle(c,x,y,3*r,'#ffffdd');
    }
    c.globalCompositeOperation='source-over';
  }
  function drawDust(time) {
    const w=embers.canvas.clientWidth, h=embers.canvas.clientHeight;
    embers.clearRect(0,0,w,h);
    for (const {x,y,r,phase,speed} of dust) {
      const px = x*w + Math.sin(phase+time*.4)*9, py = ((y-time*speed)%1+1)%1*h;
      const alpha=(.44+.33*Math.sin(time*1.2+phase))*Math.min(1,w/900);
      if (r>1.12) glow(embers,px,py,r*6,'248,172,66',alpha*.65);
      circle(embers,px,py,r,`rgba(253,213,144,${alpha})`);
    }
  }

  let drawMesh, trails, active = !reduce.matches, frame, previous=0, elapsed=0;
  let yaw=0, pitch=0, cursorX=0, cursorY=0;
  function resize() {
    const ratio = Math.min(devicePixelRatio || 1, 2);
    const width = Math.min(1760, Math.max(1,Math.round(root.clientWidth*Math.max(1.5,ratio))));
    const height = Math.round(width*840/880);
    for (const canvas of [surface,overlay.canvas]) {
      canvas.width=width;
      canvas.height=height;
    }
    overlay.setTransform(width/880,0,0,height/840,0,0);
    embers.canvas.width=Math.round(embers.canvas.clientWidth*ratio);
    embers.canvas.height=Math.round(embers.canvas.clientHeight*ratio);
    embers.setTransform(ratio,0,0,ratio,0,0);
    paint(0);
  }
  function paint(dt) {
    elapsed += dt;
    const ease=1-Math.exp(-dt*4);
    yaw += (cursorX*.15+Math.sin(elapsed*.5)*.046-yaw)*ease;
    pitch += (cursorY*.09+Math.sin(elapsed*.69)*.015-pitch)*ease;
    const angle = drawMesh ? [Math.cos(yaw),Math.sin(yaw),Math.cos(pitch),Math.sin(pitch)] : [1,0,1,0];
    if (surface.width > 1) {
      drawMesh?.(angle,elapsed);
      if (trails) drawTrails(trails,angle,elapsed);
    }
    drawDust(elapsed);
  }
  function animate(now) {
    if (now-previous>=1000/30-1) {
      paint(Math.min(.075,(now-previous)/1000));
      previous=now;
    }
    frame=requestAnimationFrame(animate);
  }
  function sync() {
    cancelAnimationFrame(frame);
    motion.setAttribute('aria-pressed',String(active));
    motion.querySelector('span').textContent=active?'动效开启':'动效关闭';
    if (active && !document.hidden) {
      previous=performance.now();
      frame=requestAnimationFrame(animate);
    }
  }
  function fallback() {
    drawMesh=null;
    root.classList.add('fallback');
    surface.hidden=true;
    paint(0);
  }
  drawHalo();
  const gl = surface.getContext('webgl2',{alpha:true,antialias:true,powerPreference:'low-power'});
  try {
    const model=geometry(window.MOXA_MESH);
    trails=buildTrails(model);
    if (gl) drawMesh=renderer(gl,model);
    else fallback();
  } catch (err) {
    console.warn('3D 场景已切换到静态模式',err);
    fallback();
  }
  resize();
  sync();
  surface.addEventListener('webglcontextlost', fallback);
  window.addEventListener('resize', resize);
  document.addEventListener('pointermove', e => {
    if (!active || e.pointerType==='touch') return;
    cursorX=e.clientX/innerWidth-.5;
    cursorY=e.clientY/innerHeight-.5;
  },{passive:true});
  document.addEventListener('pointerleave',()=>{cursorX=cursorY=0;});
  document.addEventListener('visibilitychange', sync);
  motion.addEventListener('click',()=>{ active=!active; sync(); });
  reduce.addEventListener('change',()=>{ active=!reduce.matches; sync(); });
})();
