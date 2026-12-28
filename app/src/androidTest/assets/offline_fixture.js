const saved=[], drafts={};
window.ASDSNative={
  getOfflineConfig:()=>JSON.stringify({
    ok:true,contract_version:'1.0',capabilities:{features:{billable_km_on_time:true,time_span_breaks:true}},
    customers:[{id:71,label:'Beispiel'}],default_km_rate:'0.80',
    appointments:[{id:5,customer_id:71,start_at:'2026-12-31 22:30:00',end_at:'2027-01-01 02:30:00',label:'Test'}],
    vehicles:[{id:6,label:'Beispielfahrzeug'}],trip_types:[{code:'private',label:'Privat'}],
    expense_categories:[{code:'test',label:'Test'}]
  }),
  listQueue:()=>'[]',getOfflineConfigAt:()=>0,
  loadDraft:key=>drafts[key]||'',saveDraft:(key,label,body)=>drafts[key]=body,
  deleteDraft:key=>delete drafts[key],
  enqueueForm:(url,method,body)=>{
    const params=new URLSearchParams(body);
    saved.push({id:params.get('client_id'),kind:params.get('kind'),data:JSON.parse(params.get('payload'))});
    return params.get('client_id')
  }
};
window.alert=message=>{throw Error(message)};
async function runScenario() {
  const form=document.getElementById('form'), kind=document.getElementById('kind');
  const field=name=>form.elements.namedItem(name);
  const select=k=>{kind.value=k;kind.onchange()};
  const check=(v,label)=>{if(!v)throw Error(label)};
  const set=(name,value)=>{field(name).value=value;field(name).dispatchEvent(new Event('change',{bubbles:true}))};
  const submit=async()=>{check(form.checkValidity(),'Invalid '+kind.value);await form.onsubmit({preventDefault:()=>{}})};
  set('appointment_id',5);
  check(field('fk_soc').value==='71' && field('end_date').value==='2027-01-01','appointment');
  document.getElementById('begin').click();document.getElementById('pause').click();
  check(document.getElementById('save-entry').disabled,'save guard');
  select('trip');select('time');
  check(document.getElementById('pause').textContent==='Weiterarbeiten','timer restored');
  document.getElementById('pause').click();
  check(document.getElementById('pause').textContent!=='Weiterarbeiten','timer resumed');
  document.getElementById('end').click();set('appointment_id',5);
  set('description','Test');set('break_minutes','15');set('billable_km','13.5');
  check(field('km_rate').value==='0.80','rate');
  await submit();
  check(saved.length===1 && saved[0].data.break_minutes===15 && saved[0].data.billable_km==='13.50' &&
      saved[0].data.appointment_id==='5' && saved[0].data.end_date==='2027-01-01','time payload');
  select('expense_customer');set('fk_soc',71);set('category','test');set('label','Test');set('amount_ttc','10.10');
  const canvas=document.createElement('canvas');
  canvas.width=1700;canvas.height=80;
  canvas.getContext('2d').fillText('ASDS TEST',10,24);
  const png=await new Promise(resolve=>canvas.toBlob(resolve,'image/png'));
  const files=new DataTransfer();
  files.items.add(new File([png],'synthetic.png',{type:'image/png'}));
  field('receipt').files=files.files;
  await submit();
  const receipt=saved[1].data.receipt;
  check(receipt.type==='image/jpeg' && receipt.data.startsWith('data:image/jpeg;base64,'),'compressed receipt');
  const picture=new Image();picture.src=receipt.data;await picture.decode();
  check(picture.width===1600 && picture.height>0,'bounded receipt');
  check(saved.length===2 && saved[1].kind==='expense_customer' && saved[1].data.amount_ttc==='10.10','expense');
  select('trip');set('fk_vehicle','6');set('trip_type','private');set('km_start','15');set('km_end','16');await submit();
  check(saved.length===3 && saved[2].data.trip_type==='private' && !saved[2].data.purpose,'trip');
  check(new Set(saved.map(x=>x.id)).size===3,'unique local ids');
}
