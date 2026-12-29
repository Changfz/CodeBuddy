// 图表用等距采样和分段三次插值，切换周期时从当前曲线平滑过渡到新曲线。
// sales 为「新→旧」排列的日净收入，前 period 条是本周期，后 period 条是上一周期；
// y 轴上限按数据动态取整，避免真实营业额超过固定 10000 时被裁掉。
function createChart({sales,dateAt,format}) {
  const find=selector=>document.querySelector(selector);
  const getSales=typeof sales==='function'?sales:()=>sales;
  const plot=find('#plot'),tip=find('#tip'),cross=find('#cross'),past=find('#past');
  const points=175, left=47, top=15;
  let width,height,period=7,day=0,index=6,compare=true,values,shown,frame,animated=false,yMax=10000;
  const xx=n=>left+n*(width-left-23);
  const yy=amount=>top+(1-amount/yMax)*(height-48);
  // 把数据最大值向上取到 1/2/2.5/5/10 的整倍数，让网格线保持好看的数字。
  function niceMax(max){
    if(!(max>0))return 10000;
    const raw=max/5, exp=Math.floor(Math.log10(raw)), base=Math.pow(10,exp), f=raw/base;
    let nice;
    if(f<=1)nice=1; else if(f<=2)nice=2; else if(f<=2.5)nice=2.5;
    else if(f<=5)nice=5; else nice=10;
    return nice*base*5;
  }
  function sample(data){
    const delta=data.slice(1).map((v,i)=>v-data[i]);
    const slope=data.map((_,i)=>{
      if(i===0 || i===data.length-1)return 0;
      const a=delta[i-1],b=delta[i];return a*b>0?2*a*b/(a+b):0;
    });
    return Array.from({length:points},(_,k)=>{
      const x=k/(points-1)*(period-1),i=Math.min(Math.floor(x),period-2),t=x-i;
      return data[i]+delta[i]*t*t*(3-2*t)+slope[i]*t*(t-1)**2+slope[i+1]*t*t*(t-1);
    });
  }
  function axes(){
    const step=yMax/5, decimals=step<1?1:0;
    const rows=Array.from({length:6},(_,i)=>{
      const y=yy(i*step);
      return `<line x1="${left}" y1="${y}" x2="${xx(1)}" y2="${y}" stroke="#e8edf1" stroke-dasharray="${i?'4 4':'none'}"/><text x="${left-10}" text-anchor="end" y="${y+4}">${format(i*step,decimals)}</text>`;
    });
    const ticks=period===7?[0,1,2,3,4,5,6]:[0,5,10,15,20,25,29];
    find('#axes').innerHTML=rows.join('')+ticks.map(i=>`<text x="${xx(i/(period-1))}" text-anchor="middle" y="${height-7}">${dateAt(day+period-i-1,true)}</text>`).join('');
    plot.setAttribute('aria-valuemax',period);
  }
  function draw(series){
    shown=series;
    const lines=series.map(row=>row.map((y,i)=>`${i?'L':'M'}${xx(i/(points-1)).toFixed(2)} ${yy(y).toFixed(2)}`).join(''));
    find('#revenue').setAttribute('d',lines[0]);
    past.setAttribute('d',lines[1]);
    find('#area').setAttribute('d',`${lines[0]}L${xx(1)} ${yy(0)}H${left}Z`);
    find('#dots').innerHTML=(period===7?[0,1,2,3,4,5,6]:[29]).map(i=>{
      const n=i/(period-1),x=xx(n),y=yy(series[0][Math.round(n*(points-1))]);
      return `${n===1?`<circle cx="${x}" cy="${y}" r="10" fill="#e1eff9"/>`:''}<circle cx="${x}" cy="${y}" r="${n===1?4.9:3.6}" stroke="#47799f" stroke-width="2.2" fill="white"/>`;
    }).join('');
  }
  function hide(){cross.setAttribute('visibility','hidden');tip.hidden=true;}
  function resize(){
    width=plot.clientWidth;height=plot.clientHeight;
    if(!width || !height)return;
    hide();axes();if(shown)draw(shown);
  }
  function show(i,display=true){
    index=Math.min(period-1,Math.max(0,i));
    const value=values[0][index], old=values[1][index], date=dateAt(day+period-index-1,true);
    plot.setAttribute('aria-valuenow',index+1);plot.setAttribute('aria-valuetext',`${date} 净收入 ${value} 元${compare?'，上周期 '+old+' 元':''}`);
    if(!display)return;
    const x=xx(index/(period-1)), y=yy(value);
    cross.setAttribute('visibility','visible');cross.setAttribute('transform',`translate(${x},${y})`);
    cross.firstElementChild.setAttribute('y2',yy(0)-y);
    tip.innerHTML=`${date}<div>净收入<b>¥${format(value,2)}</b></div>${compare?`<div>上一周期<span>¥${format(old,2)}</span></div>`:''}`;
    tip.hidden=false;tip.style.left=(x+172<width?x+17:x-164)+'px';tip.style.top=Math.max(0,Math.min(height-tip.offsetHeight-25,y-40))+'px';
  }
  function set(span,offset){
    cancelAnimationFrame(frame);hide();period=span;day=offset;
    values=[0,period].map(start=>getSales().slice(start+day,start+day+period).reverse());
    yMax=niceMax(Math.max(1,...values[0],...values[1]));
    const target=values.map(sample);
    const from=shown || target.map(row=>row.map(v=>v*.72));
    find('.period').classList.toggle('monthly',period===30);
    document.querySelectorAll('[data-span]').forEach(btn=>btn.setAttribute('aria-pressed',+btn.dataset.span===period));
    axes();show(period-1,false);
    if(!animated) {draw(target);return;}
    const start=performance.now(),duration=shown?420:720;
    function morph(now){
      const t=Math.max(0,Math.min((now-start)/duration,1)),k=1-(1-t)**3;
      if(t===1){draw(target);return;}
      draw(from.map((row,j)=>row.map((v,i)=>v+(target[j][i]-v)*k)));
      frame=requestAnimationFrame(morph);
    }
    morph(start);
  }
  plot.addEventListener('pointermove',e=>show(Math.round((e.clientX-plot.getBoundingClientRect().left-left)/(xx(1)-left)*(period-1))));
  plot.addEventListener('pointerleave',hide);
  plot.addEventListener('focus',()=>show(index));plot.addEventListener('blur',hide);
  plot.addEventListener('keydown',e=>{
    const move={ArrowRight:index+1,ArrowUp:index+1,ArrowLeft:index-1,ArrowDown:index-1,Home:0,End:period-1};
    if(e.key in move){e.preventDefault();show(move[e.key]);}else if(e.key==='Escape')hide();
  });
  resize();new ResizeObserver(resize).observe(plot);
  return {
    set,
    setMotion(on){animated=on;if(!on && values){cancelAnimationFrame(frame);draw(values.map(sample));}},
    toggle(){compare=!compare;past.style.opacity=compare?1:0;find('#compare').setAttribute('aria-pressed',compare);show(index,!tip.hidden);}
  };
}
