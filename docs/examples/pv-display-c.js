const m = new MonitorContext(C,64);
const bg = m.AddRectFilled(0,0,192,128,"091522");
const head = m.AddRectFilled(0,0,192,21,"162C41");
const title = m.AddText(7,5,11,"FFFFFF");
title.Text("PV SYSTEM");
const state = m.AddText(98,6,9,"52E5B1");

const sun = m.AddText(8,27,9,"FFD166");
sun.Text("SOLAR");
const solar = m.AddText(91,25,11,"FFFFFF");
const rail1 = m.AddRectFilled(8,40,184,47,"24394C");
const yellow = m.AddRectFilled(8,40,8,47,"FFD166");

const mode = m.AddText(8,54,9,"73CAFF");
const grid = m.AddText(91,52,11,"FFFFFF");
const rail2 = m.AddRectFilled(8,67,184,74,"24394C");
const blue = m.AddRectFilled(8,67,8,74,"73CAFF");
const scale = m.AddText(8,79,8,"9FB6CC");

const line = m.AddRectFilled(8,92,184,93,"30465A");
const label = m.AddText(8,99,9,"56E2B1");
label.Text("AKKU");
const charge = m.AddText(121,97,11,"FFFFFF");
const rail3 = m.AddRectFilled(8,112,184,121,"24394C");
const mint = m.AddRectFilled(8,112,8,121,"56E2B1");

every(20) {
    let pv = getMeterData("PV-a81a5f08-b39");
    if (!pv.available) {
        state.Text("OFFLINE");
        state.Color("FF826F");
        mode.Text("NETZ");
        solar.Text("-- W");
        grid.Text("-- W");
        charge.Text("-- %");
        scale.Text("Keine Messdaten");
        yellow.Size(0,7);
        blue.Size(0,7);
        mint.Size(0,9);
    } else {
        state.Text("NETZ OK");
        state.Color("56E2B1");
        if (pv.emergency) {
            state.Text("NETZAUSFALL");
            state.Color("FF826F");
        }
        var g = pv.gridWatts;
        mode.Text("NETZ");
        if (g > 0) mode.Text("BEZUG");
        if (g < 0) {
            mode.Text("EINSPEISUNG");
            g = 0-g;
        }
        let p = pv.pvWatts;
        var peak = 1000;
        if (p > peak) peak = p;
        if (g > peak) peak = g;
        if (peak%1000 > 0) peak = peak+1000;
        peak = peak-peak%1000;
        let s = pv.batterySoc;
        solar.Text(((p*10-p*10%1)/10)+" W");
        grid.Text(((g*10-g*10%1)/10)+" W");
        charge.Text(((s*10-s*10%1)/10)+" %");
        scale.Text("0  -  "+(peak/1000)+" kW");
        yellow.Size(176*p/peak,7);
        blue.Size(176*g/peak,7);
        mint.Size(176*s/100,9);
    }
    renderMonitor(C,m);
}
