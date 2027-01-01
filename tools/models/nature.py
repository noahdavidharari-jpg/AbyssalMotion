from kit import *
leaf2 = [(0, 0), (.14, .05), (.4, .11), (.7, .09), (1, 0), (.7, -.09), (.4, -.11), (.14, -.05)]

model('tree', 'nature', 'Árvore', 'Tree', [
    P('Tronco', '8A5A3B', su(.08, cap((0, -1, 0), (0, .1, 0), .13, .09), cap((0, -.35, 0), (.28, .1, 0), .05), cap((0, -.2, 0), (-.25, .15, .05), .05), cap((0, -.98, 0), (.16, -1.02, .08), .07, .04), cap((0, -.98, 0), (-.14, -1.02, .1), .07, .04)), r=.85),
    P('Folhas', '57B04C', su(.1, ball(.46, 0, .5, 0), ball(.34, .42, .25, .08), ball(.34, -.42, .28, 0), ball(.34, .05, .25, .4), ball(.34, 0, .28, -.38), ball(.32, .2, .8, .1), ball(.27, -.22, .78, .12)), r=.7)])
model('pine', 'nature', 'Pinheiro', 'Pine tree', [
    P('Tronco', '7C5236', cyl(.11, .5, .03, y=-.85), r=.85),
    P('Folhas', '2F8F5B', U(*[lathe([(0, y), (w, y), (w * 1.02, y + .05), (.03, y + h), (0, y + h)], .03) for y, w, h in ((-.68, .58, .75), (-.25, .47, .68), (.15, .34, .62))]), r=.7)])
model('palm', 'nature', 'Palmeira', 'Palm tree', [
    P('Tronco', 'A9794F', tube([(-.3, -1, 0), (-.22, -.5, 0), (-.05, .05, 0), (.12, .5, 0)], .085).add(lambda x, y, z: .012 * np.sin(y * 42)), r=.8),
    P('Folhas', '4DAF4A', ext(leaf2, .055, .025, .03).rx(-90).warp(lambda x, y, z: (x * 1.05, y - .42 * np.sin(np.clip(x, 0, 1.1) * 2.9) * .55 + .75 * np.clip(x, 0, 2) ** 2.2 * .75 - .25 * np.abs(z), z * .78)).rep(8).mv(.12, .5, 0), r=.6, tol=1.6, fine=1.3),
    P('Cocos', '6B4226', ball(.085, .03, .42, .1) | ball(.085, .21, .41, .05) | ball(.08, .1, .41, -.1), r=.6)], turn=-15)
model('cactus', 'nature', 'Cacto', 'Cactus', [
    P('Cacto', '4FA65B', su(.06, cap((0, -.55, 0), (0, .7, 0), .25), tube([(.1, -.1, 0), (.5, -.08, 0), (.56, .05, 0), (.56, .35, 0)], .12), tube([(-.1, .1, 0), (-.45, .12, 0), (-.52, .22, 0), (-.52, .55, 0)], .11)).add(lambda x, y, z: .014 * np.cos(14 * np.arctan2(z, x)) * (np.hypot(x, z) < .36)), r=.6),
    P('Vaso', 'D9774A', lathe([(0, -1), (.28, -1), (.36, -.62), (.42, -.62), (.42, -.5), (.3, -.5), (0, -.5)], .02), r=.7), P('Terra', '5B3D2B', cyl(.34, .06, .02, y=-.48), r=.95),
    P('Flor', 'FF5C93', su(.03, *[ell(.11, .045, .06, .1).rz(35).ry(k * 72) for k in range(5)]).mv(0, .93, 0), r=.5)])
model('mushroom', 'nature', 'Cogumelo', 'Mushroom', [
    P('Chapéu', 'E23B3B', lathe([(0, .0), (.55, -.02), (.8, 0), (.86, .09), (.74, .42), (.45, .68), (.0, .78)], .02, 5), r=.35),
    P('Pintas', 'FFF6E8', (lathe([(0, .0), (.55, -.02), (.8, 0), (.86, .09), (.74, .42), (.45, .68), (.0, .78)], .065, 5) & U(*[ball(r, *p) for r, p in ((.2, (.1, .78, .15)), (.16, (.62, .42, .35)), (.15, (-.35, .58, .48)), (.13, (.18, .36, .78)), (.16, (-.72, .33, .2)), (.14, (-.45, .2, .72)), (.16, (.5, .5, -.45)), (.17, (-.4, .55, -.5)), (.12, (.72, .15, .5)))])), r=.4),
    P('Pé', 'F6E7CF', lathe([(0, -.9), (.3, -.9), (.34, -.72), (.24, -.35), (.22, .05), (0, .05)], .02, 5), r=.6), P('Saia', 'FFF6E8', lathe([(.2, -.12), (.42, -.26), (.44, -.23), (.24, -.02)], .012, 0), r=.6)])
model('daisy', 'nature', 'Margarida', 'Daisy', [
    P('Pétalas', 'FFFFFF', U(*[ell(.3, .13, .045, .42).ry(8).rz(k * 30) for k in range(12)]).rx(-25).mv(0, .45, .1), r=.5), P('Miolo', 'FFC531', ell(.2, .2, .12).rx(-25).mv(0, .48, .15), r=.7),
    P('Caule', '4FA24A', tube([(0, -1, 0), (.04, -.5, -.02), (-.02, 0, 0), (0, .42, .06)], .035), r=.6), P('Folhas', '5DB855', U(ell(.26, .03, .1, .26).rz(35).mv(.03, -.55, 0), ell(.24, .03, .1, -.24).rz(-40).mv(.02, -.35, 0)), r=.6)], turn=-15)
model('sunflower', 'nature', 'Girassol', 'Sunflower', [
    P('Pétalas', 'FFC21A', U(*[ell(.24, .095, .03, .5).rz(k * 360 / 15) for k in range(15)], *[ell(.22, .09, .03, .44, 0, .04).rz(12 + k * 360 / 15) for k in range(15)]).rx(-15).mv(0, .35, .1), r=.5),
    P('Miolo', '6B3F22', ell(.33, .33, .1).add(lambda x, y, z: .012 * np.sin(38 * x) * np.sin(38 * y)).rx(-15).mv(0, .36, .15), r=.9), P('Caule', '4B9A45', tube([(0, -1.05, 0), (.03, -.5, 0), (0, .3, .02)], .045), r=.6),
    P('Folhas', '58B04E', U(ell(.3, .03, .16, .3).rz(30).mv(.03, -.65, 0), ell(.28, .03, .15, -.28).rz(-32).mv(.02, -.4, 0)), r=.6)], turn=-15)
model('tulip', 'nature', 'Tulipa', 'Tulip', [
    P('Flor', 'F0507A', U(*[ell(.2, .4, .12, 0, .08, .16).rx(8).ry(k * 120) for k in range(3)], *[ell(.19, .36, .1, 0, .06, .15).rx(3).ry(60 + k * 120) for k in range(3)]).mv(0, .52, 0), r=.45),
    P('Caule', '4FA24A', cap((0, -1, 0), (0, .25, 0), .04), r=.6), P('Folhas', '5DB855', U(ell(.12, .5, .05).rx(8).rz(-18).mv(.17, -.55, .04), ell(.12, .42, .05).rz(20).mv(-.15, -.62, 0)), r=.55)])
model('leaf', 'nature', 'Folha', 'Leaf', [
    P('Folha', '55B14B', ext(spline([(0, -.7), (.35, -.45), (.48, 0), (.3, .5), (0, .95), (-.3, .5), (-.48, 0), (-.35, -.45)], 5, True), .05, .02).warp(lambda x, y, z: (x, y, z - .35 * np.abs(x) + .15 * y * y)), r=.5),
    P('Nervuras', '8AD17A', U(cap((0, -1, 0), (0, .85, 0), .04, .025), *[cap((0, y, 0), (s * w, y + w * .7, 0), .026, .018) for y, w in ((-.45, .28), (-.2, .36), (.08, .32), (.35, .22)) for s in (1, -1)]).warp(lambda x, y, z: (x, y, z - .35 * np.abs(x) + .15 * y * y - .025)), r=.5)], turn=-20, up=0)
model('rock', 'nature', 'Pedra', 'Rock', [P('Pedra', '8E969E', ell(.95, .62, .75).add(lambda x, y, z: .07 * np.sin(3.1 * x + 1) * np.cos(2.7 * y) + .05 * np.sin(5 * z + 2 * x) + .03 * np.sin(8 * y + 3 * x)) & U(half(.6, .7, .4, .62)) & half(-.7, .5, .5, .68) & half(.2, .3, .93, .6) & half(0, -1, 0, .42), r=.9),
    P('Musgo', '6FA34F', ell(.45, .1, .32, -.15, .5, .05).add(lambda x, y, z: .03 * np.sin(11 * x) * np.cos(9 * z)), r=.95)])
model('mountain', 'nature', 'Montanha', 'Mountain', (lambda s: [P('Rocha', '7D8794', s, r=.9, tol=1.5), P('Neve', 'FFFFFF', s.rnd(.02) & S(lambda x, y, z: (.34 + .09 * np.sin(9 * np.arctan2(z, x)) - y) * .7), r=.6, tol=1.5), P('Grama', '6BAA55', s.rnd(.016) & S(lambda x, y, z: y + .38 + .06 * np.sin(7 * np.arctan2(z, x) + 1)), r=.9, tol=1.5)])(
    (lathe([(0, -.7), (1, -.7), (.6, -.1), (.2, .6), (.05, .85), (0, .88)], .02) | lathe([(0, -.7), (.7, -.7), (.3, -.05), (.05, .25), (0, .28)], .02).mv(.55, 0, .35)).add(lambda x, y, z: (.07 * np.sin(6 * np.arctan2(z, x) + 3 * y) + .03 * np.sin(13 * np.arctan2(z, x) + 6 * y)) * np.clip(np.hypot(x, z) * 2, 0, 1)) & half(0, -1, 0, .7)))
model('island', 'nature', 'Ilha', 'Island', [
    P('Areia', 'F2D798', ell(.95, .2, .8, 0, -.5, 0) & half(0, -1, 0, .55), r=.9), P('Mar', '2FA8D8', cyl(1.25, .14, .05, y=-.58).add(lambda x, y, z: .012 * np.sin(8 * x) * np.cos(7 * z)), r=.08, a=.82),
    P('Tronco', 'A9794F', tube([(.1, -.4, 0), (.14, -.05, 0), (.02, .3, 0), (-.12, .55, 0)], .055), r=.8),
    P('Folhas', '4DAF4A', ext(leaf2, .05, .022, .025).rx(-90).warp(lambda x, y, z: (x * 1.7, (y - .2 * np.sin(np.clip(x, 0, .7) * 4.5) + .7 * np.clip(x, 0, 2) ** 2) * 1.5, z * 1.3)).sc(1).rep(7).mv(-.12, .55, 0), r=.6, tol=1.5, fine=1.2), P('Cocos', '6B4226', ball(.055, -.08, .5, .06) | ball(.05, -.17, .5, .04), r=.6),
    P('Pedras', '8E969E', ell(.16, .11, .13, -.55, -.33, .25) | ell(.1, .07, .08, -.38, -.33, .42), r=.9)])
fl = lambda k, h, s=0.: lathe([(0, -.75), (.28, -.72), (.46, -.45), (.45, -.15), (.3, .2), (.14, .5), (.03, .85), (0, .9)], 0, 4).sc(k, h, k).warp(lambda x, y, z: (x - .16 * np.sin(3.2 * y + s) * np.clip(y + .7, 0, 2), y, z - .08 * np.sin(4 * y + 1 + s) * np.clip(y + .7, 0, 2)))
model('fire', 'nature', 'Fogo', 'Fire', [
    P('Chama de fora', 'FF6A1F', su(.08, fl(1, 1), fl(.55, .62, 2).mv(.34, -.28, .1), fl(.5, .55, 4).mv(-.36, -.33, 0)), r=.6, g=.9), P('Chama do meio', 'FFB52B', fl(.66, .68, .5).mv(0, -.22, .2), r=.6, g=1.), P('Chama de dentro', 'FFF0A0', fl(.38, .42, 1).mv(0, -.4, .36), r=.6, g=1.)], up=5)
model('campfire', 'nature', 'Fogueira', 'Campfire', [
    P('Lenha', '85532F', U(*[cap((.62, -.68, 0), (-.5, -.42, 0), .1).ry(k * 60) for k in range(6)]), r=.85), P('Chama de fora', 'FF6A1F', su(.06, fl(.72, .75).mv(0, .1, 0), fl(.4, .5, 2).mv(.24, -.1, .1), fl(.38, .45, 4).mv(-.25, -.13, 0)), r=.6, g=.9),
    P('Chama de dentro', 'FFC83B', fl(.46, .5, .5).mv(0, -.05, .17), r=.6, g=1.), P('Pedras', '8C9299', U(*[ell(.17, .13, .14, .8, -.72, 0).ry(k * 40 + 10 * (k % 2)) for k in range(9)]), r=.9)])
model('cloud', 'nature', 'Nuvem', 'Cloud', [P('Nuvem', 'FFFFFF', su(.12, ball(.42, 0, .1, 0), ball(.32, .45, -.02, .05), ball(.3, -.46, -.04, 0), ball(.24, .8, -.14, 0), ball(.22, -.78, -.15, .02), ball(.28, .2, -.05, .28), ball(.27, -.2, -.05, .26), ball(.28, .1, -.02, -.28)) & half(0, -1, 0, .32), r=.9)], up=5)
model('storm', 'nature', 'Nuvem de chuva', 'Storm cloud', [P('Nuvem', '7C8AA0', su(.12, ball(.4, 0, .45, 0), ball(.3, .43, .33, .05), ball(.3, -.44, .32, 0), ball(.22, .75, .22, 0), ball(.2, -.74, .22, .02), ball(.27, .15, .3, .25), ball(.27, 0, .3, -.25)), r=.9),
    P('Raio', 'FFD42E', ext([(.1, .1), (-.2, -.42), (.0, -.42), (-.12, -.95), (.28, -.26), (.07, -.26), (.24, .1)], .14, .03), r=.4, g=.8), P('Gotas', '49B6F2', U(*[su(.05, ball(.07, x, y, z), cap((x, y, z), (x + .03, y + .17, z), .05, .01)) for x, y, z in ((.5, -.25, .1), (.66, -.6, 0), (-.45, -.3, .05), (-.62, -.7, 0), (-.36, -.85, -.1), (.42, -.85, .1))]), r=.1)], up=5)
model('rainbow', 'nature', 'Arco-íris', 'Rainbow', [P(n, c, tz(.95 - k * .105, .056, 0, -.35, 0) & half(0, -1, 0, .35), r=.5) for k, (n, c) in enumerate((('Vermelho', 'F4434E'), ('Laranja', 'FF9233'), ('Amarelo', 'FFD43B'), ('Verde', '4CC268'), ('Azul', '3D9BF0'), ('Roxo', '9A5BE0')))] + [
    P('Nuvens', 'FFFFFF', su(.07, ball(.2, 0, 0, 0), ball(.15, .2, -.04, .03), ball(.15, -.2, -.04, 0), ball(.14, .05, -.03, .14)).arr((.69, -.38, .03), (-.69, -.38, .03)), r=.9)], up=5, turn=-18)
model('sun', 'nature', 'Sol', 'Sun', [P('Sol', 'FFC627', ball(.56), r=.5, g=.55), P('Raios', 'FF9F1C', U(*[lathe([(0, .68), (.11, .68), (.0, .98)], .035).rz(k * 30) for k in range(12)]), r=.5, g=.45)], up=0)
model('moon', 'nature', 'Lua', 'Crescent moon', [P('Lua', 'FFE08A', ext([(.95 * math.cos(a), .95 * math.sin(a)) for a in np.linspace(.95, 5.95, 40)] + [(.36 + .74 * math.cos(a), .12 + .74 * math.sin(a)) for a in np.linspace(5.1, 1.5, 26)], .42, .13, .0), r=.6, g=.25)], up=0, turn=-20)
model('drop', 'nature', 'Gota de água', 'Water drop', [P('Água', '3FB3F5', lathe([(0, -.9), (.3, -.85), (.56, -.6), (.62, -.3), (.48, .08), (.22, .48), (.06, .85), (0, .95)], 0, 5), r=.06, a=.85)], up=0)
model('snowflake', 'nature', 'Floco de neve', 'Snowflake', [P('Gelo', 'BFE9FF', U(*[U(cap((0, 0, 0), (0, .92, 0), .055), cap((0, .5, 0), (.24, .74, 0), .045), cap((0, .5, 0), (-.24, .74, 0), .045), cap((0, .26, 0), (.15, .41, 0), .04), cap((0, .26, 0), (-.15, .41, 0), .04)).rz(k * 60) for k in range(6)], ext(ngon(6, .17), .15, .03)), r=.15)], up=0)
model('snowman', 'nature', 'Boneco de neve', 'Snowman', [P('Neve', 'FFFFFF', su(.04, ball(.5, 0, -.55, 0), ball(.36, 0, .12, 0), ball(.26, 0, .6, 0)), r=.8), P('Nariz', 'FF8A2B', cap((0, .6, .22), (0, .58, .55), .055, .012), r=.6), P('Olhos e botões', '24272E', ball(.035, .09, .69, .235) | ball(.035, -.09, .69, .235) | ball(.045, 0, .25, .34) | ball(.045, 0, .07, .36), r=.4),
    P('Cachecol', 'E33C4B', tor(.23, .075, 0, .38, 0) | cap((.12, .36, .22), (.2, .05, .36), .07), r=.8), P('Chapéu', '2B2F3A', cyl(.33, .05, .02, y=.8) | cyl(.21, .32, .03, y=.95), r=.6), P('Braços', '7A4E31', U(cap((.3, .2, 0), (.8, .45, .05), .03), cap((.62, .37, .03), (.75, .55, .1), .02), cap((-.3, .2, 0), (-.8, .4, .05), .03), cap((-.62, .33, .03), (-.72, .52, .08), .02)), r=.9)])
model('potted-plant', 'nature', 'Planta no vaso', 'Potted plant', [P('Vaso', 'F3EFE6', lathe([(0, -1), (.3, -1), (.4, -.4), (.33, -.4), (.3, -.5), (0, -.5)], .025), r=.35), P('Terra', '5B3D2B', cyl(.32, .08, .02, y=-.5), r=.95),
    P('Folhas', '3FA45B', U(*[ell(.15, .43, .05, 0, .42, 0).warp(lambda x, y, z: (x, y, z - .45 * y * y)).rx(t).ry(a).mv(0, -.45, 0) for a, t in ((0, 18), (72, 24), (144, 16), (216, 26), (288, 20), (36, 4), (160, 6), (260, 2))]), r=.45, tol=1.4, fine=1.3)])
