"""Generates Operation Deep Well (level 4): Site 9 on Vorsk Ridge, and checks everything can be reached.

The surface (north strip) is a snowy ridge: forest, the fenced compound in front of the mountain, the
radar on the summit, the LZ in the east valley. Under the mountain, walled off by bedrock, three floors:
Level 1 (security and admin), Level 2 (labs and power), Level 3 (the hangar and the silo). Pairs of
digit pads are lifts and stairs between them (see Floors.kt):
  1 tunnel portal <-> L1 entry hall      2 vent intake <-> L1 utility room
  3 cargo tunnel  <-> L1 loading bay     4 freight lift L1 <-> L2
  5 stairs L1 <-> L2                     6 lift L2 <-> L3 (hangar)
  7 silo ladder L3 <-> the silo hatch on the surface (the way out)
"""
import math, random, sys
from collections import deque

W, H = 220, 170
R = random.Random(9)
g = [['B'] * W for _ in range(H)]

def put(x, y, c): g[y][x] = c
def fill(x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1): g[y][x] = c
def box(x0, y0, x1, y1, floor='.', wall='#'):
    fill(x0, y0, x1, y1, wall)
    fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, floor)
def place(x, y, c, over='*.'):
    if g[y][x] in over: g[y][x] = c

# =================================================================== the surface
SURF = 58
fill(0, 0, W - 1, SURF, '*')
for _ in range(900):
    x, y = R.randrange(2, W - 2), R.randrange(2, SURF - 1)
    g[y][x] = 'h'
for _ in range(160):
    x, y = R.randrange(2, W - 3), R.randrange(2, SURF - 2)
    g[y][x] = 'r'
    if R.random() < 0.5: g[y + 1][x] = 'r'

# The mountain face along the north of the compound (the facility's under it).
fill(64, 0, 186, 9, 'B')
# The compound: fence round a cleared yard.
fill(60, 10, 190, 50, '*')
for x in range(60, 191): put(x, 10, 'l'); put(x, 50, 'l')
for y in range(10, 51): put(60, y, 'l'); put(190, y, 'l')
fill(61, 11, 189, 49, '*')
# Main road: from the west edge along the valley, through the south gate, up to the tunnel portal.
fill(1, 53, 124, 55, 'a')
fill(120, 9, 124, 55, 'a')
for x in range(120, 125): put(x, 50, 'a')
# The tunnel portal into the mountain: a cut in the rock, the lift-down at its end.
fill(118, 2, 126, 9, 'B'); fill(119, 3, 125, 9, 'a')
fill(119, 0, 125, 2, 'B')
fill(120, 3, 123, 4, '1')
put(119, 9, 'L'); put(125, 9, 'L')
# The checkpoint in front of it: a booth, sandbags, a lamp.
box(113, 13, 117, 17); put(117, 15, 'D'); put(115, 15, 'F')
for x in (127, 128, 129): put(x, 14, 'u')
for x in (127, 128, 129): put(x, 19, 'u')
put(119, 13, 'L'); put(125, 20, 'L')

# Motor pool (west yard): trucks, a garage, fuel; the cargo tunnel ramp into the rock.
fill(66, 26, 100, 46, 'a')
for (x, y) in [(70, 30), (76, 30), (82, 30), (70, 38), (76, 38)]:
    fill(x, y, x + 3, y + 5, 'v')
box(86, 34, 100, 46, floor='.'); put(86, 40, 'D'); put(93, 34, 'D'); put(98, 44, 'F')
for (x, y) in [(88, 36), (89, 36), (88, 37), (95, 44), (96, 44)]: put(x, y, 'b')
fill(78, 2, 86, 9, 'B'); fill(79, 4, 85, 25, 'a')
fill(80, 4, 84, 5, '3')
put(78, 20, 'L'); put(86, 20, 'L')

# Barracks hut and a mess tent (east yard).
box(140, 30, 158, 42, floor=','); put(149, 30, 'D'); put(140, 36, 'D'); put(156, 40, 'F')
for k in range(4): put(143 + k * 4, 33, 'c'); put(143 + k * 4, 39, 'c')
box(160, 14, 172, 22, floor='.'); put(166, 22, 'D'); put(170, 16, 'F')
# The silo hatch: a ring of concrete with hazard posts, the ladder head in the middle (shut until the way out).
fill(160, 30, 176, 44, '.')
for (x, y) in [(160, 30), (176, 30), (160, 44), (176, 44)]: put(x, y, 'o')
fill(167, 36, 169, 38, '7')
put(162, 32, 'L'); put(174, 42, 'L')

# Guard towers with searchlights, at two corners of the fence.
for (tx, ty) in [(62, 12), (184, 44)]:
    box(tx, ty, tx + 4, ty + 4, floor='.')
    put(tx + 2, ty + 4 if ty < 30 else ty, 'D')
    put(tx + 2, ty + 2, 'Q')
# Lamps along the road and yard.
for x in range(20, 120, 14): put(x, 52, 'L')
for y in range(22, 50, 9): put(126, y, 'L')

# The radar station on the summit (north-east, outside the fence).
box(196, 4, 214, 16, floor='.'); put(205, 16, 'D'); put(196, 10, 'D'); put(212, 6, 'F')
fill(199, 6, 202, 9, 'o')
for (x, y) in [(207, 7), (208, 7), (207, 12)]: put(x, y, 'c')
fill(192, 17, 218, 22, '*')

# The vent intake on the ridge to the west: a fenced stack, the shaft head.
fill(34, 8, 46, 18, '*')
for x in range(34, 47): put(x, 8, 'l'); put(x, 18, 'l')
for y in range(8, 19): put(34, y, 'l'); put(46, y, 'l')
put(40, 18, '*'); put(41, 18, '*')
fill(39, 11, 42, 12, 'n')
fill(39, 14, 40, 15, '2')

# The LZ in the east valley.
fill(198, 40, 214, 52, '*')
fill(201, 43, 211, 50, 'X')

# A frozen pond below the vent ridge.
for y in range(24, 36):
    for x in range(14, 34):
        if ((x - 24) / 10.0) ** 2 + ((y - 30) / 6.0) ** 2 < 1: g[y][x] = 'i'

# The reinforcements come up the road from the west.
put(2, 54, 'U')

# Start: in the trees, south-west.
fill(4, 40, 16, 50, '*')
put(9, 46, 'P'); put(7, 45, 'T'); put(11, 45, 'T'); put(8, 48, 'T')

for x in range(W): put(x, 0, '#') if g[0][x] != 'B' else None
for y in range(SURF + 1): put(0, y, '#'); put(W - 1, y, '#')
for x in range(W): put(x, SURF, '#')

# =================================================================== Level 1: security and admin
L1 = (8, 76, 104, 120)
box(*L1)
fill(9, 96, 103, 99, '.')                  # the main corridor
def room(x0, y0, x1, y1, floor='.', doors=()):
    box(x0, y0, x1, y1, floor=floor)
    for (x, y) in doors: put(x, y, 'D')
room(8, 76, 30, 96, doors=[(20, 96)])                       # entry hall (from the portal)
fill(19, 80, 22, 81, '1')
room(30, 76, 56, 96, doors=[(42, 96)])                      # loading bay (from the cargo tunnel)
fill(34, 80, 38, 81, '3')
for (x, y) in [(44, 82), (45, 82), (44, 83), (50, 88), (51, 88), (46, 92)]: put(x, y, 'c')
fill(48, 80, 53, 82, 'n')
room(56, 76, 72, 96, doors=[(64, 96)])                      # security room
put(60, 80, 'R'); put(70, 94, 'F')
for x in range(59, 70): put(x, 84, 'c') if x % 2 else None
room(72, 76, 86, 96, floor=':', doors=[(79, 96)])           # the security chief's office
put(78, 81, 'c'); put(79, 81, 'c'); put(84, 94, 'F')
room(86, 76, 104, 96, doors=[(95, 96)])                     # armoury
for y in (80, 84, 88): fill(89, y, 101, y, 'c')
room(8, 99, 40, 120, doors=[(24, 99)])                      # mess hall
for (x, y) in [(14, 104), (20, 104), (26, 104), (14, 110), (20, 110), (26, 110)]: fill(x, y, x + 3, y, 'c')
put(36, 116, 'F')
room(40, 99, 66, 120, floor=',', doors=[(53, 99)])          # barracks
for x in range(43, 64, 4): put(x, 103, 'c'); put(x, 116, 'c')
room(66, 99, 80, 120, doors=[(73, 99)])                     # utility room (the vent comes out here)
fill(70, 113, 71, 114, '2')
for (x, y) in [(68, 102), (69, 102), (77, 102)]: put(x, y, 'n')
room(80, 99, 104, 120, doors=[(90, 99)])                    # lift lobby
fill(88, 108, 91, 111, '4')
fill(100, 103, 101, 104, '5')
put(83, 117, 'F')
for x in range(14, 100, 12): put(x, 97, 'L')

# =================================================================== Level 2: labs and power
L2 = (118, 76, 214, 120)
box(*L2)
fill(119, 96, 213, 99, '.')
room(118, 76, 142, 96, doors=[(130, 96)])                   # lift lobby
fill(126, 84, 129, 87, '4')
fill(138, 79, 139, 80, '5')
put(121, 79, 'F')
room(142, 76, 162, 96, floor='e', doors=[(152, 96)])        # lab A
for y in (80, 85, 90): fill(145, y, 158, y, 'c')
put(143, 94, 'F')
room(162, 76, 182, 96, floor='e', doors=[(172, 96)])        # lab B
for (x, y) in [(166, 80), (167, 80), (174, 82), (175, 82), (170, 88), (171, 88)]: put(x, y, 'n')
put(163, 94, 'F')
room(182, 76, 198, 96, floor=':', doors=[(190, 96)])        # the lead scientist's office
put(186, 80, 'c'); put(187, 80, 'c'); put(195, 93, 'F')
room(198, 76, 214, 96, floor='=', doors=[(206, 96)])        # the director's office
put(204, 80, 'c'); put(205, 80, 'c'); put(206, 80, 'c'); put(212, 93, 'F')
room(118, 99, 162, 120, floor='e', doors=[(140, 99)])       # power plant
fill(124, 104, 131, 110, 'n'); fill(136, 104, 143, 110, 'n'); fill(148, 104, 155, 110, 'n')
put(140, 116, 'F'); put(121, 117, 'F')
for (x, y) in [(133, 112), (134, 112), (133, 113), (146, 113), (147, 113)]: put(x, y, '~')   # leaking coolant
room(162, 99, 186, 120, floor='e', doors=[(174, 99)])       # lab C
for y in (103, 108, 113): fill(165, y, 182, y, 'c')
put(184, 117, 'F')
room(186, 99, 214, 120, doors=[(200, 99)])                  # lift to the hangar
fill(196, 108, 199, 111, '6')
put(189, 117, 'F')
for x in range(124, 212, 12): put(x, 97, 'L')

# =================================================================== Level 3: the hangar
L3 = (30, 134, 190, 166)
box(*L3)
room(30, 134, 52, 166, doors=[(52, 150)])                   # lift lobby
fill(38, 148, 41, 151, '6')
put(33, 137, 'F')
room(52, 134, 172, 166, floor='e', doors=[(52, 150)])       # the hangar (its wall is the lobby's: its door again)
cx, cy, rr = 116, 150, 9
for y in range(cy - rr, cy + rr + 1):
    for x in range(cx - rr, cx + rr + 1):
        if (x - cx) ** 2 + (y - cy) ** 2 <= rr * rr: g[y][x] = 'x'
# The warhead stands on its gantry at (105, 150), just west of the silo (Level.warhead: not a map marker).
for (x, y) in [(70, 140), (70, 160), (90, 140), (90, 160), (140, 140), (140, 160), (160, 140), (160, 160)]:
    put(x, y, 'o')
for (x, y) in [(60, 138), (61, 138), (60, 162), (62, 162), (150, 145), (151, 145), (150, 155), (151, 155)]: put(x, y, 'c')
fill(78, 147, 82, 153, 'n')
put(57, 137, 'F'); put(168, 137, 'F'); put(57, 163, 'F'); put(168, 163, 'F')
room(172, 134, 190, 150, floor='.', doors=[(172, 145)])     # launch control, glass onto the hangar
for y in (138, 139, 140): put(172, y, 'w')
put(186, 137, 'F'); fill(180, 140, 184, 140, 'c')
put(182, 144, 'V')                                          # the director, at the launch console
room(172, 150, 190, 166, floor='.', doors=[(172, 158)])     # maintenance: the ladder up the silo shaft
fill(182, 156, 184, 158, '7')
put(186, 163, 'F')

# =================================================================== security: blast doors, ducts, panels, scientists
# Blast doors (&) come down across the corridors in a lockdown; the air ducts (t) get round each one,
# crouched. L1: from the mess hall to the lift lobby. L2: from the power plant to the hangar lift.
# L3: from the hangar lift lobby into the hangar.
for (x, y) in [(56, 97), (56, 98), (162, 97), (162, 98), (53, 150)]: put(x, y, '&')
def duct(path):
    for (ax, ay), (bx, by) in zip(path, path[1:]):
        for x in range(min(ax, bx), max(ax, bx) + 1):
            for y in range(min(ay, by), max(ay, by) + 1): put(x, y, 't')
duct([(20, 120), (20, 121), (95, 121), (95, 120)])
duct([(130, 120), (130, 121), (200, 121), (200, 120)])
duct([(40, 166), (40, 167), (62, 167), (62, 166)])
# Alarm panels (!) on Level 2's walls, where the scientists work.
for (x, y) in [(141, 94), (161, 78), (181, 94), (185, 100), (150, 98)]: put(x, y, '!')
# Scientists (p): two in lab A, one each in labs B and C, and the lead scientist in his office.
for (x, y) in [(152, 82), (155, 92), (170, 84), (170, 106), (190, 86)]: put(x, y, 'p')

# =================================================================== hostiles
E = [
    # surface (14)
    (63, 13, 'N'), (185, 45, 'N'),                          # tower snipers
    (115, 19, 'E'), (128, 16, 'E'), (122, 22, 'S'),         # checkpoint
    (74, 44, 'E'), (92, 28, 'E'),                           # motor pool
    (148, 36, 'E'), (152, 38, 'S'),                         # barracks
    (166, 28, 'E'),                                         # by the silo hatch
    (203, 13, 'E'), (209, 19, 'E'),                         # radar
    (100, 48, 'K'),                                         # the dog handler
    (40, 22, 'E'),                                          # the vent stack
    # level 1 (10)
    (24, 88, 'E'), (46, 90, 'E'), (62, 88, 'E'), (68, 92, 'S'), (80, 88, 'E'),
    (96, 92, 'H'), (30, 106, 'E'), (54, 110, 'E'), (92, 104, 'E'), (60, 97, 'E'),
    # level 2 (8)
    (134, 92, 'E'), (150, 88, 'E'), (176, 90, 'S'), (204, 88, 'E'),
    (130, 114, 'E'), (158, 114, 'H'), (174, 110, 'E'), (196, 104, 'E'),
    # level 3 (8)
    (46, 142, 'E'), (66, 150, 'E'), (96, 142, 'S'), (98, 158, 'E'),
    (132, 146, 'H'), (150, 160, 'E'), (178, 142, 'E'), (178, 160, 'E'),
]
for x, y, c in E:
    assert g[y][x] in '*a.,:=e', (x, y, c, g[y][x])
    put(x, y, c)

ROUTES = [
    [(30, 52), (110, 52), (110, 57), (30, 57)],             # the road
    [(64, 20), (64, 48), (110, 48), (110, 20)],             # west yard
    [(130, 24), (182, 24), (182, 48), (130, 48)],           # east yard
    [(192, 20), (216, 20), (216, 30), (192, 30)],           # round the radar
    [(12, 97), (100, 97)],                                  # L1 corridor
    [(122, 98), (210, 98)],                                 # L2 corridor
    [(56, 138), (168, 138), (168, 162), (56, 162)],         # hangar walk
]
for r in ROUTES:
    for (x, y) in r:
        if g[y][x] in 'hrj': g[y][x] = '*'

rows = [''.join(r) for r in g]

# =================================================================== checks
SOLID = set('#ochvw%ruWnlQxjBo')   # ducts (t) and blast doors (&, open until a lockdown) are walkable
def walkable(x, y):
    return 0 <= x < W and 0 <= y < H and (rows[y][x] not in SOLID or rows[y][x] == 'D')
pads = {}
for y in range(H):
    for x in range(W):
        if rows[y][x] in '123456789': pads.setdefault(rows[y][x], []).append((x, y))
def clusters(cells):
    left = set(cells); out = []
    while left:
        s = left.pop(); c = [s]; q = [s]
        while q:
            x, y = q.pop()
            for n in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                if n in left: left.remove(n); c.append(n); q.append(n)
        out.append(c)
    return out
jumps = {}
for d, cells in pads.items():
    cl = clusters(cells)
    assert len(cl) == 2, (d, len(cl))
    a, b = cl
    if d == '7': continue                    # the silo ladder's shut until the way out opens
    for p in a: jumps[p] = b[0]
    for p in b: jumps[p] = a[0]
start = next((x, y) for y in range(H) for x in range(W) if rows[y][x] == 'P')
seen = {start}; q = deque([start])
while q:
    x, y = q.popleft()
    nbrs = [(x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)]
    if (x, y) in jumps: nbrs.append(jumps[(x, y)])
    for n in nbrs:
        if n not in seen and walkable(*n): seen.add(n); q.append(n)
bad = 0
for y in range(H):
    for x in range(W):
        if rows[y][x] in 'IXFTEHSNKRCLDQ123456789p!VU' and (x, y) not in seen:
            if rows[y][x] == '7' and y < 60: continue   # the hatch end: up top, reached from below at the end
            # Fuse boxes and lamps sit in corners; doors and searchlights are solid-ish: check a neighbour.
            if rows[y][x] in 'FLDQ!' and any(n in seen for n in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1))): continue
            print('UNREACHABLE', rows[y][x], x, y); bad += 1
for r in ROUTES:
    for p in r:
        if p not in seen: print('UNREACHABLE route', p); bad += 1
if bad: sys.exit(1)
# Strict: on foot alone, each floor's own pads, objectives and exits must reach each other.
def comp(s0):
    seen2 = {s0}; q2 = deque([s0])
    while q2:
        x, y = q2.popleft()
        for n in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if n not in seen2 and walkable(*n): seen2.add(n); q2.append(n)
    return seen2
def first(ch, ymin, ymax, xmin=0, xmax=W):
    return next((x, y) for y in range(ymin, ymax) for x in range(xmin, xmax) if rows[y][x] == ch)
floors = {
    'surface': (start, ['1', '2', '3', '7', 'X'], 0, 60, 0, W),
    'L1': (first('1', 70, 125), ['1', '2', '3', '4', '5', 'R'], 70, 125, 0, 110),
    'L2': (first('4', 70, 125, 110), ['4', '5', '6'], 70, 125, 110, W),
    'L3': (first('6', 130, H), ['6', '7', 'V'], 130, H, 0, W),
}
for name, (s0, need, y0, y1, x0, x1) in floors.items():
    c = comp(s0)
    for ch in need:
        cell = first(ch, y0, y1, x0, x1)
        if cell not in c: print('NOT ON FOOT', name, ch, cell); bad += 1
# In a lockdown the blast doors are walls: the ducts must still join each floor's lifts.
SOLID.add('&')
for name, (s0, need, y0, y1, x0, x1) in floors.items():
    c = comp(s0)
    for ch in need:
        if ch in 'XRV' or (name == 'surface'): continue
        cell = first(ch, y0, y1, x0, x1)
        if cell not in c: print('LOCKDOWN CUTS OFF', name, ch, cell); bad += 1
SOLID.discard('&')
if bad: sys.exit(1)
out = sys.argv[1] if len(sys.argv) > 1 else None
if out: open(out, 'w').write(''.join('            "%s",\n' % r for r in rows))
print('ok', W, H, 'hostiles', len(E), 'links', sorted(pads))
