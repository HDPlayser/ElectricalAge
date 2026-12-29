const m=new MonitorContext(C,128);
const bg=m.AddRectFilled(0,0,384,256,"081521");
const top=m.AddRectFilled(125,6,259,51,"302B21");
const left=m.AddRectFilled(5,171,91,224,"103431");
const right=m.AddRectFilled(293,171,379,224,"112E46");
const mid=m.AddRectFilled(140,171,244,224,"203044");
const foot=m.AddRectFilled(0,231,384,256,"122438");
const sun=m.AddText(137,12,13,"FFD067");
sun.Text("SOLAR");
const solar=m.AddText(137,30,15,"FFFFFF");
const bat=m.AddText(13,178,13,"52E6BA");
bat.Text("AKKU");
const soc=m.AddText(13,199,13,"FFFFFF");
const net=m.AddText(303,178,13,"70C7FF");
net.Text("NETZ");
const status=m.AddText(303,199,12,"70C7FF");
const home=m.AddText(151,178,13,"DDEBFF");
home.Text("HAUS");
const total=m.AddText(151,199,13,"FFFFFF");
const info=m.AddText(10,237,12,"A6BBD0");

const a=m.AddLine(127,48,38,165,"FFD067",3);
const a1=m.AddLine(38,165,40,151,"FFD067",3);
const a2=m.AddLine(38,165,51,159,"FFD067",3);
const b=m.AddLine(257,48,346,165,"FFD067",3);
const b1=m.AddLine(346,165,344,151,"FFD067",3);
const b2=m.AddLine(346,165,333,159,"FFD067",3);
const c=m.AddLine(192,54,192,165,"FFD067",3);
const c1=m.AddLine(192,165,184,153,"FFD067",3);
const c2=m.AddLine(192,165,200,153,"FFD067",3);
const d=m.AddLine(94,198,135,198,"52E6BA",3);
const d1=m.AddLine(135,198,124,191,"52E6BA",3);
const d2=m.AddLine(135,198,124,205,"52E6BA",3);
const e=m.AddLine(290,198,249,198,"70C7FF",3);
const e1=m.AddLine(249,198,260,191,"70C7FF",3);
const e2=m.AddLine(249,198,260,205,"70C7FF",3);

const pa=m.AddText(7,66,13,"FFD067");
const pb=m.AddText(300,66,13,"FFD067");
const pc=m.AddText(202,102,13,"FFD067");
const pd=m.AddText(87,149,13,"52E6BA");
const pe=m.AddText(219,149,13,"70C7FF");
every(20){
let p=getMeterData("PV-a81a5f08-b39");
var w=0;
w=p.pvToBatteryWatts;
a.Visible(p.available && w>0);a1.Visible(p.available && w>0);a2.Visible(p.available && w>0);pa.Visible(p.available && w>0);
pa.Text(((w*10-w*10%1)/10)+" W");
if(w>0 && w<0.1) pa.Text("<0.1 W");

w=p.pvToGridWatts;
b.Visible(p.available && w>0);b1.Visible(p.available && w>0);b2.Visible(p.available && w>0);pb.Visible(p.available && w>0);
pb.Text(((w*10-w*10%1)/10)+" W");
if(w>0 && w<0.1) pb.Text("<0.1 W");

w=p.pvToLoadWatts;
c.Visible(p.available && w>0);c1.Visible(p.available && w>0);c2.Visible(p.available && w>0);pc.Visible(p.available && w>0);
pc.Text(((w*10-w*10%1)/10)+" W");
if(w>0 && w<0.1) pc.Text("<0.1 W");

w=p.batteryToLoadWatts;
d.Visible(p.available && w>0);d1.Visible(p.available && w>0);d2.Visible(p.available && w>0);pd.Visible(p.available && w>0);
pd.Text(((w*10-w*10%1)/10)+" W");
if(w>0 && w<0.1) pd.Text("<0.1 W");

w=p.gridToLoadWatts;
e.Visible(p.available && w>0);e1.Visible(p.available && w>0);e2.Visible(p.available && w>0);pe.Visible(p.available && w>0);
pe.Text(((w*10-w*10%1)/10)+" W");
if(w>0 && w<0.1) pe.Text("<0.1 W");

w=p.pvWatts;solar.Text(((w*10-w*10%1)/10)+" W");
w=p.power;total.Text(((w*10-w*10%1)/10)+" W");
soc.Text(((p.batterySoc*10-p.batterySoc*10%1)/10)+" %");
status.Color("70C7FF");
status.Text("OK");
if(p.exporting) status.Text("EXPORT");
if(p.gridImportWatts>0) status.Text("BEZUG");
if(p.emergency){
status.Text("AUSFALL");
status.Color("FF776B");
}
let h=p.lossWatts;
info.Text("Verlust  "+((h*10-h*10%1)/10)+" W");
if(!p.available){
solar.Text("--");
total.Text("--");
soc.Text("--");
status.Text("--");
info.Text("OFFLINE   /   Keine Messdaten");
}
renderMonitor(C,m);
}
