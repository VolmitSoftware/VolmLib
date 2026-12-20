"""VolmitAtlas pack icon, drawn on a 64-pixel grid."""
from PIL import Image, ImageDraw


def icon():
    image = Image.new('RGB', (64, 64))
    draw = ImageDraw.Draw(image)

    def shape(color, *vertices):
        draw.polygon(vertices, '#' + color)

    def stripe(color, x, y, width):
        draw.line((x, y, x + width - 1, y), '#' + color)

    def pine(x, y, height, dark, light):
        top = y - height
        draw.line((x, top, x, y), '#' + dark)
        for i in range(4):
            w = max(1, (i + 2) * height // 21)
            base = top + (i + 2) * height // 6
            shape(dark, (x, base - w - 2), (x - w, base), (x, base - 1),
                  (x + w, base + 1), (x + 1, base - 2))
            if height >= 11:
                shape(light, (x, base - w - 1), (x - w, base), (x - w // 2, base - 1),
                      (x - 1, base - 2))
                stripe('84d58c', x - w, base, max(1, w // 3))
            else:
                stripe(light, x - w, base, 1)
            if w > 1:
                stripe(light, x - w + 1, base - 1, max(1, w // 2))

    # Dusk, with a peach rim around the sun.
    for y, color in [(0, '433187'), (3, '6243ad'), (6, '8753be'), (9, 'b85db2'),
                     (12, 'e9719c'), (15, 'ff8977'), (19, 'ffab6b'), (23, 'ffda84')]:
        draw.rectangle((0, y, 63, 63), '#' + color)
    for x, y in [(5, 3), (10, 7), (23, 3), (30, 6), (48, 2), (60, 7)]:
        stripe('ffe5ce', x, y, 1)
    for x, y in [(16, 4), (54, 5)]:
        stripe('fff1cf', x - 1, y, 3)
        draw.line((x, y - 1, x, y + 1), '#fff1cf')
    draw.ellipse((6, 8, 24, 26), '#ffb673')
    draw.ellipse((7, 9, 23, 25), '#fff6b4')
    for x, y, w in [(0, 16, 7), (0, 17, 13), (1, 19, 5), (20, 14, 7),
                    (41, 11, 9), (47, 10, 6), (56, 16, 8)]:
        stripe('ffba8e', x, y, w)

    # Layered ridges and the central granite spire.
    shape('c96b91', (0, 18), (9, 25), (19, 19), (27, 25), (37, 24),
          (51, 13), (60, 21), (63, 17), (63, 40), (0, 40))
    shape('865198', (0, 21), (8, 28), (18, 22), (22, 25), (51, 29),
          (58, 20), (63, 23), (63, 43), (0, 43))
    shape('39346e', (5, 39), (24, 19), (27, 19), (36, 6), (39, 6),
          (46, 17), (48, 17), (57, 32), (63, 35), (63, 45), (5, 45))
    shape('7155a1', (37, 7), (34, 21), (31, 22), (25, 32), (21, 30),
          (14, 34), (24, 19), (27, 19))
    shape('e78b91', (37, 6), (30, 20), (26, 21), (20, 28), (24, 19), (27, 19))
    shape('59529b', (39, 9), (46, 17), (48, 17), (56, 31),
          (49, 25), (48, 26), (43, 18), (43, 22))
    shape('aba8f3', (38, 6), (39, 6), (46, 17), (48, 17), (50, 21),
          (44, 19), (41, 15), (42, 19), (38, 15), (36, 21), (34, 16))
    shape('fff2d3', (36, 6), (38, 6), (36, 12), (36, 15), (34, 14),
          (31, 19), (30, 17), (27, 21), (24, 20), (27, 18))
    shape('8775be', (29, 34), (36, 22), (34, 28), (36, 26), (35, 34))
    shape('3e427e', (0, 26), (7, 30), (12, 28), (21, 32), (27, 30),
          (32, 34), (45, 26), (52, 30), (63, 24), (63, 47), (0, 47))

    # Pines on the far bank.
    for x in range(0, 66, 3):
        y = 35 - abs(30 - x) // 4
        pine(x, y + 3, 5 + (x * 7 % 4), '162d52', '30647a')
    shape('162d52', (0, 28), (21, 34), (34, 36), (63, 27), (63, 54), (0, 54))
    shape('3b8890', (17, 34), (29, 36), (44, 33), (39, 39), (21, 39))
    stripe('fff4bb', 23, 36, 12)

    # A channel between two stepped cliffs.
    shape('161934', (0, 32), (10, 32), (10, 35), (18, 35), (18, 38),
          (28, 38), (28, 52), (20, 56), (0, 56))
    shape('393161', (16, 38), (27, 38), (27, 52), (24, 50), (24, 44),
          (21, 45), (21, 48), (16, 48))
    shape('161934', (38, 38), (43, 38), (43, 34), (54, 34), (54, 29),
          (63, 29), (63, 54), (38, 54))
    for x, y, w, h in [(38, 39, 3, 12), (43, 35, 5, 11), (49, 35, 3, 5), (54, 30, 4, 9)]:
        draw.rectangle((x, y, x + w, y + h), '#493a77')
        draw.line((x, y, x, y + h // 2), '#9b6089')
    for x, y, w in [(0, 31, 11), (9, 34, 10), (17, 37, 11), (38, 37, 6),
                    (43, 33, 12), (54, 28, 10)]:
        stripe('205565', x, y + 2, w)
        stripe('53b994', x, y + 1, w)
        stripe('c1ea83', x, y, w)
    draw.rectangle((27, 37, 38, 53), '#2186e0')
    for x, w, height, color in [(27, 2, 12, '5aedfb'), (29, 5, 16, 'baffff'),
                                (32, 4, 14, '41ddf7'), (35, 2, 11, '87fffa'),
                                (37, 2, 8, '46d0ef'), (30, 1, 9, 'ffffff')]:
        draw.rectangle((x, 37, x + w - 1, 37 + height), '#' + color)
    stripe('ffffff', 26, 37, 13)
    stripe('ffffff', 28, 38, 9)
    draw.rectangle((0, 53, 63, 63), '#155bb5')
    for x, y, w in [(15, 53, 36), (20, 54, 24), (23, 55, 14), (29, 56, 12),
                    (26, 57, 8), (22, 58, 18), (30, 60, 8), (26, 62, 5)]:
        stripe('1ccde7', x, y, w)
    for x, y, w in [(23, 52, 19), (25, 51, 15), (29, 50, 5), (36, 50, 2),
                    (19, 54, 11), (33, 54, 9), (27, 56, 7), (31, 58, 5),
                    (25, 49, 1), (40, 48, 1), (31, 46, 1)]:
        stripe('d6fff5', x, y, w)

    # Foreground silhouettes frame the water and carry the eye toward the summit.
    for x, y, h in [(14, 38, 12), (47, 33, 11), (56, 31, 17), (20, 52, 10),
                    (9, 51, 27), (3, 48, 19), (49, 53, 15), (59, 52, 27)]:
        pine(x, y, h, '090f25', '277477')
    shape('10132b', (0, 43), (9, 47), (13, 47), (13, 51), (20, 51),
          (20, 54), (26, 56), (14, 58), (20, 63), (0, 63))
    shape('10132b', (42, 57), (45, 52), (54, 52), (54, 47), (63, 45),
          (63, 63), (35, 63), (53, 57))
    for x, y, w in [(15, 57, 9), (39, 59, 6), (13, 59, 8), (17, 61, 6),
                    (20, 63, 7), (25, 58, 3), (36, 55, 8), (43, 56, 8)]:
        stripe('208ee0', x, y, w)
    for x, y, w in [(0, 45, 7), (6, 47, 8), (13, 51, 8), (18, 54, 5),
                    (44, 52, 10), (53, 48, 11), (40, 61, 10), (4, 60, 6)]:
        stripe('235068', x, y + 1, w)
        stripe('26af92', x, y, w)
        stripe('b7e966', x, y, w // 2)
    for x, y in [(4, 58), (6, 59), (10, 57), (54, 56), (56, 55), (60, 58), (47, 60)]:
        stripe('ef6899', x, y, 2)
        stripe('ffc473', x, y - 1, 1)
    return image.resize((256, 256), Image.Resampling.NEAREST)
