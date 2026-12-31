import glob, re, sys
yarn, fabric = sys.argv[1], sys.argv[2]
classes = set()
for f in glob.glob(yarn + '/mappings/**/*.mapping', recursive=True):
    stack = []
    for line in open(f):
        p = line.split()
        if p and p[0] == 'CLASS':
            ind = len(line) - len(line.lstrip('\t'))
            stack = stack[:ind]
            name = (p[2] if len(p) > 2 else p[1])
            name = name if not stack else stack[-1] + '.' + name.split('$')[-1].split('/')[-1]
            stack.append(name.replace('/', '.'))
            classes.add(stack[-1])
fab = set()
for f in glob.glob(fabric + '/**/*.java', recursive=True):
    m = re.search(r'/java/(net/fabricmc/.*)\.java$', f)
    if m:
        fab.add(m.group(1).replace('/', '.'))
bad = 0
for f in glob.glob('src/**/*.java', recursive=True):
    for imp in re.findall(r'^import (net\.(?:minecraft|fabricmc)\.[\w.]+);', open(f).read(), re.M):
        ok = imp in classes if imp.startswith('net.minecraft') else imp in fab or imp.startswith('net.fabricmc.loader.') or imp.startswith('net.fabricmc.api.')
        if not ok:
            bad += 1
            print(f, imp, '-> candidates:', [c for c in (classes | fab) if c.endswith('.' + imp.split('.')[-1])])
print('unresolved imports:', bad)
