import json, math, csv, sys, collections

def ring_area_centroid(ring, k):
    # 평면 근사(경도에 cos(lat) 보정) 신발끈 공식. 반환: (부호있는 면적, cx, cy) — cx는 보정된 x
    a = cx = cy = 0.0
    n = len(ring)
    for i in range(n - 1):
        x0, y0 = ring[i][0] * k, ring[i][1]
        x1, y1 = ring[i + 1][0] * k, ring[i + 1][1]
        c = x0 * y1 - x1 * y0
        a += c; cx += (x0 + x1) * c; cy += (y0 + y1) * c
    a /= 2
    if a == 0: return 0.0, 0.0, 0.0
    return a, cx / (6 * a), cy / (6 * a)

def geom_polys(g):
    return g['coordinates'] if g['type'] == 'MultiPolygon' else [g['coordinates']]

d = json.load(open(sys.argv[1], encoding='utf-8'))
acc = collections.defaultdict(lambda: [0.0, 0.0, 0.0])  # area, area*x, area*y  (x는 보정 전 경도로 환산)
names = {}
for f in d['features']:
    p = f['properties']; code = p['sgg']
    sido_nm = p['sidonm']; parts = p['adm_nm'].split(' ')
    names.setdefault(code, ' '.join(parts[1:-1]))  # 시도·동 제외 = 시군구(일반구 포함)
    lat0 = f['geometry']['coordinates']
    first = geom_polys(f['geometry'])[0][0][0]
    k = math.cos(math.radians(first[1]))
    for poly in geom_polys(f['geometry']):
        for i, ring in enumerate(poly):
            a, cx, cy = ring_area_centroid(ring, k)
            a = abs(a) * (1 if i == 0 else -1)   # 바깥 고리는 +, 구멍은 -
            acc[code][0] += a; acc[code][1] += a * (cx / k); acc[code][2] += a * cy

rows = []
for code in sorted(acc):
    A, sx, sy = acc[code]
    rows.append((code, names[code], sy / A, sx / A))
with open(sys.argv[2], 'w', encoding='utf-8', newline='\n') as out:
    out.write('code,name,latitude,longitude\n')
    for c, n, lat, lon in rows: out.write(f'{c},{n},{lat:.6f},{lon:.6f}\n')
print(len(rows), 'rows')
