'use strict';
const $=id=>document.getElementById(id);
const text=(id,msg)=>{$(id).textContent=msg};
const show=(id,v)=>{$(id).hidden=!v};
const el=(tag,msg,cls)=>{
  const item=document.createElement(tag);
  if(msg!=null)item.textContent=msg;
  if(cls)item.className=cls;
  return item;
};
const usd=new Intl.NumberFormat('en-US',{style:'currency',currency:'USD'});
const money=n=>usd.format(n/100);
const label=s=>s.replaceAll('_',' ');
const pendingKey='cycle.pending.v1';
let busy=false,account=null,preview=null,pending=null,payPage=0,docPage=0,matches=[];
let dark=false;
try{dark=localStorage.dark==='true'}catch{}
function theme(d){
  document.body.classList.toggle('dark',d);
  text('theme',d?'Light mode':'Dark mode');
}
theme(location.hash==='#dark'||(!location.hash&&dark));
$('theme').onclick=()=>{
  const d=!document.body.classList.contains('dark');
  theme(d);
  try{localStorage.dark=String(d)}catch{}
};

async function request(path,command) {
  const opts=command?{method:'POST',headers:{'X-Lab':'local','Content-Type':'application/json'},body:JSON.stringify(command)}:{};
  const response=await fetch('/api/'+path,{...opts,signal:AbortSignal.timeout(15000),cache:'no-store'});
  if(!response.ok){
    const error=Error(response.status===409?'Subscription changed. Review the refreshed account before trying again.':'Check the command and input range.');
    error.status=response.status;
    throw error;
  }
  return response.json();
}
function message(value=''){
  text('error',value);
  show('error',!!value);
}
function controls(){
  const locked=busy||!account||!!pending||!account.collections.reconciled;
  for(const id of ['submit','advance','change'])$(id).disabled=locked;
  for(const b of document.querySelectorAll('#pay button'))b.disabled=locked;
  $('refresh').disabled=busy;
  $('retry').disabled=busy;
  show('retry',!!pending);
}
function remember(command){
  pending=command;
  try{
    if(command)sessionStorage.setItem(pendingKey,JSON.stringify(command));
    else sessionStorage.removeItem(pendingKey);
  }catch{}
}
try{pending=JSON.parse(sessionStorage.getItem(pendingKey))}catch{}
async function load(){
  const d=await request('state');
  const target=d.customer.plan==='TEAM'?0:1;
  const p=await request('preview?value='+target);
  if(p.version!==d.version)throw Error('Preview changed');
  account=d;
  preview=p;
  payPage=docPage=0;
  render();
}
async function run(command){
  if(busy)return;
  busy=true;
  controls();
  message();
  text('notice','');
  if(command){
    remember(command);
    try{
      const path=['PAID','FAILED'].includes(command.action)?'webhook':'command';
      const receipt=await request(path,command);
      remember(null);
      text('notice',receipt.applied===false?'Already recorded. No duplicate.':'Recorded '+command.action);
    }catch(e){
      if([400,409,422].includes(e.status)){
        remember(null);
        message(e.message);
      }
    }
  }
  try{await load()}
  catch{
    account=null;
    preview=null;
    show('report',false);
    show('preview',false);
    text('health','Unavailable');
    text('plan','Subscription');
    text('meter','Waiting for a consistent snapshot.');
    text('version','—');
    text('target','');
    message('Could not load a consistent statement. Refresh to reconnect.');
  }finally{
    busy=false;
    controls();
    if(pending)message('Outcome unknown for '+pending.action+' · '+pending.value+'. Use Retry request to recover the original receipt without duplicating this action.');
  }
}
function apply(action,value){
  if(!account||busy||pending)return;
  run({id:crypto.randomUUID(),action,value,expectedVersion:account.version});
}
function metrics(id,pairs){
  $(id).replaceChildren(...pairs.map(([name,n])=>{
    const item=el('div'),amount=el('dd');
    amount.append(el('b',money(n)));
    item.append(el('dt',name),amount);
    return item;
  }));
}
function clock(){
  if(!account||!$('days').validity.valid)return text('target','');
  const date=new Date(account.customer.today+'T00:00:00Z');
  date.setUTCDate(date.getUTCDate()+Number($('days').value));
  const iso=date.toISOString().slice(0,10);
  const retry=account.collections.nextRetry;
  text('target','Target '+iso+' UTC'+(retry&&retry<=iso?' · Includes a scheduled retry':''));
}
function render(){
  const d=account,c=d.customer,a=d.collections,p=preview;
  show('report',true);
  show('preview',true);
  text('health',c.today+' UTC');
  text('plan',c.plan+' plan');
  text('meter',c.meter+' unbilled units');
  text('version','V'+d.version);
  const team=c.plan==='STARTER',target=team?'Team':'Starter';
  text('change-title',target+' plan preview');
  text('period',p.remainingDays+' of '+p.periodDays+' days remaining · renews '+p.ends);
  text('credit',p.adjustment<0?'Credit now':'Charge now');
  text('adjustment',money(p.adjustment));
  text('monthly',money(p.nextPlanCents));
  text('usage-cost',money(p.unbilledUsage));
  text('next-total',money(p.nextInvoiceCents));
  text('change','Switch to '+target);
  text('plan-tip','Starter $31 · Team $93 monthly. Preview assumes no more usage before renewal.');
  text('reconciled',a.reconciled?'Reconciled':'Review balances');
  $('reconciled').classList.toggle('flag',!a.reconciled);
  metrics('numbers',[['Billed',d.billed],['Earned',d.earned],['Deferred',d.deferred],['Outstanding',a.exposure],['Paid',a.paid],['Past due',a.pastDue]]);
  metrics('settlement',[['Credits issued',a.credits],['Written off',a.writtenOff]]);
  text('next-retry',a.nextRetry?a.retryCount+' pending · Next '+a.nextRetry:'No retries scheduled');
  $('aging').replaceChildren(...a.aging.map(bucket=>{
    const group=el('div'),track=el('div',null,'track'),bar=el('span');
    bar.style.width=(a.exposure?100*bucket.cents/a.exposure:0)+'%';
    track.setAttribute('aria-hidden','true');
    track.append(bar);
    group.append(el('small',bucket.label+' · '+bucket.count+' docs'),track,el('b',money(bucket.cents)));
    return group;
  }));
  clock();payments();documents();
}
function payButton(doc,action,name){
  const b=el('button',name);
  b.dataset.action=action;
  b.setAttribute('aria-label',name+' for invoice '+doc.id);
  b.onclick=()=>apply(action,doc.id);
  return b;
}
function paging(section,page,size,total){
  show('more-'+section,total>size);
  $(section+'-back').disabled=!page;
  $(section+'-next').disabled=(page+1)*size>=total;
  return total?(page*size+1)+'–'+Math.min((page+1)*size,total)+' of '+total:'No matches';
}
function payments(){
  const filter=$('queue').value;
  const rows=account.documents.filter(d=>['OPEN','PAST_DUE'].includes(d.status)&&(!filter||d.status===filter))
    .sort((a,b)=>(a.retry||'9999').localeCompare(b.retry||'9999')||a.id-b.id);
  const limit=5;
  const subset=rows.slice(payPage*limit,payPage*limit+limit);
  $('pay').replaceChildren(...subset.map(doc=>{
    const line=el('div',null,'row'),info=el('div'),buttons=el('div',null,'group');
    info.append(el('b','#'+doc.id+' · '+money(doc.cents)),el('small',label(doc.status)+(doc.retry?' · Retry '+doc.retry+' · Attempt '+(doc.attempts+1):' · Issued '+doc.starts)));
    buttons.append(payButton(doc,'PAID','Pay'));
    if(doc.status==='OPEN')buttons.append(payButton(doc,'FAILED','Fail payment'));
    line.append(info,buttons);
    return line;
  }));
  text('pay-count',paging('pay',payPage,limit,rows.length));
  if(!rows.length)text('pay-count',filter?'No invoices in this status.':'No unpaid invoices.');
  controls();
}
function documents(){
  const status=$('status').value,q=$('search').value.trim().toLowerCase();
  matches=account.documents.filter(d=>(!status||d.status===status)&&['#'+d.id,d.kind,d.starts,d.ends].join(' ').toLowerCase().includes(q));
  const limit=30;
  $('docs').replaceChildren();
  for(const d of matches.slice(docPage*limit,docPage*limit+limit)){
    const row=$('docs').insertRow();
    for(const v of ['#'+d.id,d.starts,d.ends,d.kind,money(d.cents),money(d.earned)])row.insertCell().textContent=v;
    row.insertCell().append(el('span',label(d.status),d.status));
  }
  text('results',paging('docs',docPage,limit,matches.length)+' · Net '+money(matches.reduce((n,d)=>n+d.cents,0)));
  $('export').disabled=!matches.length;
}
$('usage').onsubmit=e=>{e.preventDefault();apply('USAGE',Number($('qty').value))};
$('clock').onsubmit=e=>{e.preventDefault();apply('ADVANCE',Number($('days').value))};
$('days').oninput=clock;
$('change').onclick=()=>apply('CHANGE',preview.toPlan==='TEAM'?1:0);
$('retry').onclick=()=>run(pending);
$('refresh').onclick=()=>run();
$('queue').onchange=()=>{payPage=0;payments()};
$('pay-next').onclick=()=>{payPage++;payments()};
$('pay-back').onclick=()=>{payPage--;payments()};
$('status').onchange=$('search').oninput=()=>{docPage=0;documents()};
$('clear').onclick=()=>{$('search').value=$('status').value='';docPage=0;documents()};
$('docs-back').onclick=()=>{docPage--;documents()};
$('docs-next').onclick=()=>{docPage++;documents()};
$('export').onclick=()=>{
  const rows=matches.map(d=>[d.id,d.starts,d.ends,d.kind,d.cents,d.earned,d.status,d.attempts,d.retry||''].join(','));
  const csv=['id,starts,ends,kind,usd_cents,earned_usd_cents,status,attempts,retry',...rows].join('\r\n')+'\r\n';
  const a=el('a');
  a.href=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}));
  a.download='cycle-'+account.customer.today+'-v'+account.version+'.csv';
  a.click();
  setTimeout(()=>URL.revokeObjectURL(a.href),30000);
};
run();

