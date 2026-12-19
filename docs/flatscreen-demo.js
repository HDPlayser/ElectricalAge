// Advanced PLC | Flatscreen 3x3 an A | reine Simulation
const ctx = new MonitorContext(A, 64);
const bg = ctx.AddRectFilled(0, 0, 192, 192, "#091522");
const title = ctx.AddText(10, 8, 12, "#EDF6FF");
title.Text("TANK 01");
const status = ctx.AddText(104, 10, 9, "#47E4C0");
const divider = ctx.AddLine(10, 26, 182, 26, "#31465C", 1);

// 100 Pixel Wasserstand entsprechen 100 Prozent.
const tank = ctx.AddRectFilled(10, 34, 84, 142, "#122D44");
const water = ctx.AddRectFilled(14, 108, 80, 138, "#137DB7");
const surface = ctx.AddLine(14, 108, 80, 108, "#6CE3FF", 2);
const frame = ctx.AddRect(10, 34, 84, 142, "#7293A8", 2);
const tick1 = ctx.AddLine(12, 63, 21, 63, "#EDF6FF", 1);
const tick2 = ctx.AddLine(12, 88, 27, 88, "#EDF6FF", 1);
const tick3 = ctx.AddLine(12, 113, 21, 113, "#EDF6FF", 1);
const mark = ctx.AddLine(14, 58, 88, 58, "#FFC15B", 2);

const actualTitle = ctx.AddText(98, 38, 9, "#90ADC4");
actualTitle.Text("FUELLSTAND");
const actual = ctx.AddText(97, 52, 16, "#6CE3FF");
const goalTitle = ctx.AddText(98, 81, 9, "#FFC15B");
goalTitle.Text("ZIEL");
const goal = ctx.AddText(97, 95, 16, "#FFC15B");
const hint = ctx.AddText(98, 125, 8, "#90ADC4");
hint.Text("Tank anklicken");

const pause = ctx.AddRectFilled(10, 152, 92, 182, "#146951");
const pauseText = ctx.AddText(27, 162, 11, "#FFFFFF");
const reset = ctx.AddRectFilled(100, 152, 182, 182, "#344761");
const resetText = ctx.AddText(121, 162, 11, "#FFFFFF");
resetText.Text("RESET");

let level = 30;
let target = 80;
let running = 1;

function paint() {
    water.Position(14, 138 - level);
    water.Size(66, level);
    surface.Points(14, 138 - level, 80, 138 - level);
    mark.Points(14, 138 - target, 88, 138 - target);
    actual.Text(level + " %");
    goal.Text(target + " %");
    if (running) {
        pauseText.Text("PAUSE");
        pause.Color("#146951");
        status.Color("#47E4C0");
        if (level == target) {
            status.Text("ZIEL ERREICHT");
        } else {
            if (level < target) {
                status.Text("FUELLEN");
            } else {
                status.Text("ABLASSEN");
            }
        }
    } else {
        status.Text("PAUSIERT");
        status.Color("#FFC15B");
        pauseText.Text("START");
        pause.Color("#2165AA");
    }
    renderMonitor(A, ctx);
}

tank.OnClick((x, y) => {
    target = 138 - y;
    if (target > 100) { target = 100; }
    if (target < 0) { target = 0; }
    paint();
});
pause.OnClick(() => {
    running = 1 - running;
    paint();
});
reset.OnClick(() => {
    level = 30;
    target = 80;
    running = 1;
    paint();
});
paint();
setInterval(() => {
    if (running && level != target) {
        if (level < target) {
            level = level + 1;
        } else {
            level = level - 1;
        }
        paint();
    }
}, 100);
