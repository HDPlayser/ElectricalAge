// Aufsteigend sortieren. Ab der angegebenen Helligkeit gilt die Stufe.
var dachSteps = [
    { ab: 0, pos: 0, winkel: 0 },
    { ab: 40, pos: 100, winkel: 20 },
    { ab: 55, pos: 100, winkel: 45 },
    { ab: 70, pos: 100, winkel: 80 }
];
var seiteSteps = [
    { ab: 0, pos: 0, winkel: 0 },
    { ab: 40, pos: 100, winkel: 10 },
    { ab: 70, pos: 100, winkel: 20 }
];
var tuerSteps = [
    { ab: 0, pos: 100, winkel: 0 },
    { ab: 25, pos: 0, winkel: 0 }
];

var markisen = [
    { kanal: "CeilingShutter", steps: dachSteps, regen: true },
    { kanal: "PoolRoof", steps: dachSteps, regen: true },
    { kanal: "PoolSide", steps: seiteSteps, regen: false },
    { kanal: "M1", steps: seiteSteps, regen: false },
    { kanal: "PoolSideDoor", steps: tuerSteps, regen: false }
];

function steuern() {
    var licht = getWirelessChannel("Daylight") * 100;
    var wetter = getWirelessChannel("Weather");
    for (var m of markisen) {
        var position = 0;
        var winkel = 0;
        if (wetter < 0.75) {
            if (wetter >= 0.25 && m.regen) {
                position = 100;
                winkel = 80;
            } else {
                for (var step of m.steps) {
                    if (licht >= step.ab) {
                        position = step.pos;
                        winkel = step.winkel;
                    }
                }
            }
        }
        setShadePositionAndAngle(m.kanal, position, winkel);
    }
}

AttachEventHandler(wirelessChannel("Daylight"), steuern);
AttachEventHandler(wirelessChannel("Weather"), steuern);
