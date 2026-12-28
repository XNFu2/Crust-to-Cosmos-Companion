"""Rebuild build/ie-reference/index.html from resources.json and screens/*.

Run after collect.py and after any new screenshot batch. Requires Pillow.
No server, CDN or browser permissions are needed to view the resulting page.
"""
import json
import re
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2] / "build/ie-reference"
LABELS = {
    "immersiveengineering": "沉浸工程",
    "immersivegeology": "沉浸地质学",
    "immersivepetroleum": "沉浸原油",
    "immersivetechnology": "沉浸科技",
    "immersive_mechanical": "沉浸机械",
    "immersiveconvergence": "Immersive Convergence",
    "crust_to_cosmos": "Crust to Cosmos",
}
ASSETS = ("structures", "models", "textures", "variants", "metadata")


def thumbnail(root, image):
    target = root / "thumbs" / image.parent.name / image.with_suffix(".jpg").name
    if not target.is_file() or target.stat().st_mtime_ns < image.stat().st_mtime_ns:
        target.parent.mkdir(parents=True, exist_ok=True)
        with Image.open(image) as source:
            source.thumbnail((512, 288), Image.Resampling.LANCZOS)
            source.convert("RGB").save(target, quality=88)
    return target.relative_to(root).as_posix()


def catalog(root):
    resources = json.loads((root / "resources.json").read_text(encoding="utf-8"))
    machines, mods = {}, {}
    for mod in resources["mods"]:
        ident = mod["id"]
        mods[ident] = {k: mod.get(k) for k in ("jar", "category", "multiblockTags", "supplementary")}
        for m in mod["machines"] + mod.get("extras", []):
            machines[ident, m["id"]] = dict(m, mod=ident, shots={})

    # IE registers this same full template under a display-only name.
    ie = "immersiveengineering"
    if (ie, "excavator_full") in machines:
        full = machines.pop((ie, "excavator_full"))
        machines[ie, "excavator_demo"] = dict(full, id="excavator_demo", name="挖掘机与斗轮",
                                               note="组合展示对应 excavator_full.nbt。")

    for folder in sorted((root / "screens").glob("*/")):
        ident = folder.name
        mods.setdefault(ident, {})
        for file in sorted(folder.iterdir()):
            match = re.fullmatch(r"(.+)-(front|rear)\.png", file.name)
            if not match and file.suffix != ".json":
                continue
            key = match[1] if match else file.stem
            if not match:
                try:
                    meta = json.loads(file.read_text(encoding="utf-8-sig"))
                except (ValueError, OSError) as err:
                    print("Invalid capture metadata:", file, err)
                    continue
                if not isinstance(meta, dict) or not meta.get("id"):
                    continue
            m = machines.setdefault((ident, key), dict(id=key, name=key, mod=ident,
                                                       kind="runtime", shots={}))
            path = file.relative_to(root).as_posix()
            if match:
                try:
                    thumb = thumbnail(root, file)
                except OSError as err:
                    print("Invalid capture:", file, err)
                    continue
                m["shots"][match[2]] = dict(full=path, thumb=thumb)
            else:
                m["capture"] = {k: meta.get(k) for k in ("kind", "size", "count", "id")}
                m["record"] = path

    im = "immersive_mechanical"
    assemblies = {
        (ie, "excavator_demo"): ("挖掘机与斗轮", ("excavator", "bucket_wheel")),
        (im, "flywheel_demo"): ("飞轮总成", ("flywheel", "flywheel_endpoint")),
        (im, "industrial_furnaces_demo"): ("工业熔炉与线圈", ("industrial_furnaces", "coil")),
        (im, "pyrolyse_oven_demo"): ("热解炉与立式线圈", ("pyrolyse_oven", "coil_vertical")),
        (im, "large_battery_demo"): ("大型蓄电池总成", ("large_battery",)),
    }
    for key, (name, parts) in assemblies.items():
        m = machines.get(key)
        if not m:
            continue
        m["name"] = name
        m["note"] = m.get("note", "") + "下方资料包含组成部件 " + " / ".join(parts) + "。"
        for field in ASSETS:
            values = list(m.get(field, []))
            for part in parts:
                values.extend(machines.get((key[0], part), {}).get(field, []))
            m[field] = list(dict.fromkeys(values))
    for ident, entry in mods.items():
        entry["name"] = LABELS.get(ident, ident)
    order = list(LABELS)
    for m in machines.values():
        for k in ASSETS:
            m.setdefault(k, [])
        if m["kind"] == "procedural":
            m["note"] = "穿墙接线器按实际导线和墙面生成，材质随方块而变。"
        if m["kind"] == "asset_only" and not m["shots"]:
            m["note"] = "在模组文件中找到相关素材，当前版本没有对应的独立多方块登记。"
        m["missing"] = {n: resources["unresolved"][n] for n in m["models"] if n in resources["unresolved"]}
    rows = sorted(machines.values(), key=lambda m: (
        order.index(m["mod"]) if m["mod"] in order else len(order),
        m["mod"], m["kind"] in ("asset_only", "procedural"), m["id"]))
    return dict(mods=mods, rows=rows)


PAGE = r"""<!doctype html>
<html lang="zh-CN">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>多方块图录 · Crust to Cosmos</title>
<style>
:root{--paper:#efece3;--ink:#202e2d;--light:#fffdf7;--line:#c9c6b9;--accent:#ae4924;--muted:#646b64;--green:#216355}
*{box-sizing:border-box}
body{margin:0;background:var(--paper);color:var(--ink);font:14px/1.6 "Microsoft YaHei UI","PingFang SC",sans-serif}
button,select,input{font:inherit;color:inherit}
button,select{cursor:pointer} button{border:1px solid var(--line);background:var(--light);padding:7px 14px;border-radius:4px}
a{color:var(--green);text-underline-offset:3px;overflow-wrap:anywhere}
button:hover,a:hover{color:var(--accent)}
button:focus-visible,a:focus-visible,select:focus-visible,input:focus-visible{outline:3px solid #df8446;outline-offset:2px}
h1,h2,h3,p{margin:0}h1{font-size:clamp(28px,3.5vw,48px);line-height:1.23;letter-spacing:.04em}
.wrap{width:min(1500px,92%);margin:auto}
header{background:#1b302d;color:#fffdf3;border-bottom:5px solid #cf7142}
header .wrap,.bar,.row{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
header .wrap{padding:32px 0;justify-content:space-between;gap:24px}
.kicker,code,.quantity,.label{font:12px/1.6 Consolas,monospace;letter-spacing:.02em}
.kicker{letter-spacing:.2em;color:#edac79;margin-bottom:8px}
.summary{display:flex;gap:28px;color:#b6ccc2}
.summary b{display:block;color:white;font:30px/1.1 Consolas,monospace}
.bar{padding:18px 0 14px}
.bar input,.bar select{background:var(--light);border:1px solid #b5b5a8;border-radius:4px;padding:10px 12px;min-height:44px;max-width:100%}
.bar input{flex:1;min-width:210px}
.row{justify-content:space-between}
#result{color:var(--muted);margin-bottom:12px}
#studies{justify-content:flex-start;margin-bottom:20px;gap:20px}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,315px),1fr));gap:18px;padding:0 0 38px}
.card{display:block;padding:0;border:1px solid var(--line);background:var(--light);overflow:hidden;text-align:left;min-width:0;border-radius:6px;box-shadow:0 2px 3px #3e30140a}
.card:hover{border-color:var(--accent);box-shadow:0 4px 12px #3e301418}
.view{display:flex;position:relative;align-items:center;justify-content:center;aspect-ratio:16/9;overflow:hidden;background-color:#263632;background-image:linear-gradient(#91b2a613 1px,transparent 1px),linear-gradient(90deg,#91b2a613 1px,transparent 1px);background-size:20px 20px}
.view>img{width:100%;height:100%;object-fit:contain;position:absolute}
.view>img.pixel{width:76%;height:76%;image-rendering:pixelated}
.view .label{position:absolute;top:10px;left:10px;background:#1b2725ed;color:#ffdbaf;border:1px solid #fffae236;border-radius:3px;padding:2px 8px}
.view .muted{color:#b5cfc3}
.body{padding:13px 15px 15px}
.card h3{font-size:18px;overflow-wrap:anywhere;margin:4px 0 0}
.card code{color:var(--muted);display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.mod{color:var(--accent);font-size:12px;font-weight:bold}
.quantity,.muted{color:var(--muted)}
dialog{width:min(1320px,96vw);max-width:none;max-height:94vh;padding:0;background:var(--light);color:var(--ink);border:0;border-radius:6px;box-shadow:0 15px 70px #0005}
dialog::backdrop{background:#112623c9}
body:has(dialog[open]){overflow:hidden}
.top{padding:16px 22px;border-bottom:1px solid var(--line);position:sticky;top:0;background:var(--light);z-index:2}
.top h2{font-size:22px;overflow-wrap:anywhere}
.panes{display:grid;grid-template-columns:minmax(0,1.55fr) minmax(320px,1fr);align-items:start}
.media{position:sticky;top:94px;padding:20px;min-width:0}
.media .view{border-radius:3px;margin:12px 0}
.media .view img{cursor:zoom-in}
.media .view img.pixel{width:95%;height:95%}
.side{min-width:0;padding:20px;border-left:1px solid var(--line)}
.side h3{font-size:16px;margin:0 0 10px}
.side h3:not(:first-child){margin-top:18px}
.on,.on:hover{background:var(--green);border-color:var(--green);color:white}
.tiles{display:grid;grid-template-columns:repeat(auto-fill,minmax(83px,1fr));gap:7px}
.tile{padding:5px;min-width:0}
.tile img{display:block;width:100%;aspect-ratio:1;object-fit:contain;image-rendering:pixelated;background:#35413f}
.tile code{display:block;text-overflow:ellipsis;overflow:hidden;white-space:nowrap;font-size:11px}
details{border-top:1px solid var(--line);padding:11px 0}
summary{cursor:pointer;font-weight:600}
details a{display:block;font:12px/1.55 Consolas,monospace;margin-top:6px}
#viewer{background:#192725;color:white}
#viewer .row{padding:12px 16px}
#viewer img{display:block;max-width:100%;margin:auto;max-height:80vh;object-fit:contain}
#viewer .pixel{image-rendering:pixelated;width:100%;height:76vh}
#viewer button{color:var(--ink)}
#viewer a{color:#ffdfb7}
#caption{overflow-wrap:anywhere}
#compare{display:grid;grid-template-columns:1fr 1fr;gap:8px}
#compare:empty{display:none}
#compare img{width:100%;display:block}
footer{border-top:1px solid var(--line);padding:20px 0 48px;color:var(--muted)}
#related{line-height:2.2;overflow-wrap:anywhere}
@media(max-width:820px){.panes{display:block}.media{position:static}.top{padding:10px 12px}.side{border:none}.top h2{font-size:18px}.summary{gap:18px}.media,.side{padding:12px}.bar select{flex:1}.top .row{gap:4px}.top button{padding:7px 10px}}
</style>
<header><div class="wrap"><div><div class="kicker">CRUST TO COSMOS &nbsp; / &nbsp; IE</div><h1>多方块图录</h1></div><div id="stats" class="summary"></div></div></header>
<main class="wrap">
<div class="bar">
<input type="search" id="search" placeholder="查找机器、模组、模型或纹理…" aria-label="查找">
<select id="mod" aria-label="按模组筛选"><option value="">全部模组</option></select>
<select id="kind" aria-label="按来源筛选"><option value="">全部条目</option><option value="shot">有实机截图</option><option value="unshot">仅素材</option><option value="template">有结构模板</option><option value="runtime">运行期组合</option><option value="extra">无模板参考</option></select>
<button id="reset">重置</button>
</div>
<div id="result" class="row" aria-live="polite"></div>
<div id="studies" class="row"></div>
<div id="grid" class="grid"></div>
<footer>
<details><summary id="relatedTitle"></summary><div id="related"></div></details>
<div class="row"><span>本地参考资料 · 原始素材归各模组作者所有</span><a href="resources.json">完整资源索引</a></div>
</footer>
</main>
<dialog id="detail" aria-labelledby="machineName">
<div class="top row"><div><div class="mod" id="maker"></div><h2 id="machineName"></h2></div>
<div class="row"><button id="prev" aria-label="上一项">←</button><button id="next" aria-label="下一项">→</button><button id="close">关闭</button></div></div>
<div class="panes">
<div class="media"><div class="row"><div class="row" id="angles"></div><a id="original" target="_blank">打开原图 ↗</a></div>
<div class="view" id="hero"></div><div id="compare"></div><div id="caption" class="muted"></div><p><button id="pin">固定当前图片对比</button></p><p id="spec" class="row"></p></div>
<div class="side" id="assets"></div>
</div>
</dialog>
<dialog id="viewer"><div class="row"><a id="full" target="_blank">打开原图 ↗</a><button id="exit">关闭大图</button></div><img id="large" alt="原图预览"></dialog>
<script>
const data=__CATALOG__;
const $=id=>document.getElementById(id), {rows,mods}=data;
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const url=s=>s.split('/').map(encodeURIComponent).join('/');
const basename=s=>s.split('/').pop(), images=m=>Object.values(m.shots), title=m=>mods[m.mod].name;
const views={front:'正面',rear:'背面'}, kinds={formed:'成型实拍',template:'模板实拍',assembly:'组合实拍'};
const preferred=m=>m.shots.front||m.shots.rear;
const status=m=>preferred(m)?(kinds[m.capture?.kind]||'实机截图'):m.kind==='asset_only'?'素材参考':m.kind==='procedural'?'程序生成':'待拍摄';
const sprite=m=>m.textures.find(n=>n.includes('/multiblock'))||m.textures[0]||m.variants[0];
$('studies').innerHTML=Object.entries(data.studies).map(([path,label])=>'<a href="'+url(path)+'" target="_blank">'+esc(label)+'</a>').join('');
const groupKeys=[...new Set(rows.map(m=>m.mod))];
const other=Object.keys(mods).filter(id=>!groupKeys.includes(id));
const stats=[[groupKeys.length,'模组'],[rows.length,'条目'],[rows.filter(preferred).length,'已拍摄'],[rows.reduce((n,m)=>n+images(m).length,0),'张实拍']];
$('stats').innerHTML=stats.map(([v,k])=>'<div><b>'+v+'</b>'+k+'</div>').join('');
$('relatedTitle').textContent='另外 '+other.length+' 个有关联记录、未发现独立机器资源的模组';
$('related').innerHTML=other.map(id=>'<code title="'+esc(mods[id].jar)+'">'+esc(id)+'</code>').join('　·　');
for(const id of groupKeys)$('mod').add(new Option(mods[id].name+'  ('+rows.filter(m=>m.mod===id).length+')',id));
const index=rows.map(m=>[title(m),m.mod,m.name,m.id,m.note,...m.structures,...m.models,...m.textures,...m.variants].join(' ').toLowerCase());
let visible=[],position=0,angle='front';
function render(){
 const terms=$('search').value.toLowerCase().trim().split(/\s+/), group=$('mod').value, filter=$('kind').value;
 visible=rows.filter((m,i)=>(!group||m.mod===group)&&terms.every(s=>index[i].includes(s))&&
 (!filter||({shot:!!preferred(m),unshot:!preferred(m),template:m.structures.length,runtime:m.kind==='runtime',extra:['asset_only','procedural'].includes(m.kind)})[filter]));
 $('result').innerHTML='<span>显示 '+visible.length+' / '+rows.length+' 项</span><span>点击查看细节 · ← → 切换机器 · Esc 返回</span>';
 $('grid').innerHTML=visible.map((m,i)=>{
 const shot=preferred(m), src=shot?.thumb||sprite(m);
 return '<button class="card" data-i="'+i+'"><div class="view">'+(src?'<img loading="lazy" class="'+(shot?'':'pixel')+'" src="'+url(src)+'" alt="">':'<span class="muted">暂无预览</span>')+
 '<span class="label">'+status(m)+(shot?'':' · '+(src?'纹理':'无图'))+'</span></div><div class="body"><div class="row"><span class="mod">'+esc(title(m))+'</span><span class="quantity">'+m.models.length+' 模型 · '+m.textures.length+' 纹理</span></div><h3>'+esc(m.name)+'</h3><code>'+esc(m.id)+'</code></div></button>';
 }).join('')||'<p>没有匹配的条目，试试其他关键词或重置筛选。</p>';
}
let pinned=null, current=null;
function compare(){
 $('pin').textContent=pinned?'取消固定对比图':'固定当前图片对比';
 $('pin').disabled=!current&&!pinned;
 $('compare').innerHTML=pinned&&current?[pinned,current].map(entry=>
 '<a target="_blank" href="'+url(entry.path)+'"><img style="image-rendering:'+(entry.pixel?'pixelated':'auto')+'" src="'+url(entry.path)+'" alt="'+esc(entry.name)+'">'+esc(entry.name)+'</a>').join(''):'';
}
$('pin').onclick=()=>{pinned=pinned?null:current;compare()};
function preview(path,label,pixel=false){
 current=path?{path,pixel,name:visible[position].name+' · '+(pixel?basename(path):views[angle])}:null;
 compare();
 $('hero').innerHTML=path?'<img class="'+(pixel?'pixel':'')+'" src="'+url(path)+'" alt="'+esc(label)+'">':'<span class="muted">暂无图像</span>';
 $('caption').textContent=label;
 $('original').hidden=!path;
 if(!path)return;
 $('original').href=url(path);
 const img=$('hero').firstElementChild;
 img.onload=()=>{if(img.isConnected)$('caption').textContent=label+' · '+img.naturalWidth+' × '+img.naturalHeight};
 img.onclick=()=>{ $('large').src=$('full').href=url(path);$('large').className=pixel?'pixel':'';$('viewer').showModal() };
}
function links(label,files,open=false){
 if(!files?.length)return '';
 return '<details '+(open?'open':'')+'><summary>'+label+' · '+files.length+'</summary>'+files.map(n=>'<a target="_blank" href="'+url(n)+'" title="'+esc(n)+'">'+esc(n.replace(/^assets\/[^/]+\//,''))+'</a>').join('')+'</details>';
}
function tiles(label,files){
 if(!files.length)return '';
 return '<h3>'+label+' · '+files.length+'</h3><div class="tiles">'+files.map(n=>'<button class="tile" data-file="'+esc(n)+'" title="'+esc(n)+'"><img loading="lazy" src="'+url(n)+'" alt=""><code>'+esc(basename(n))+'</code></button>').join('')+'</div>';
}
function show(i){
 position=(i+visible.length)%visible.length;
 const m=visible[position], capture=m.capture||{}, mod=mods[m.mod];
 $('maker').textContent=title(m)+'  /  '+(position+1)+' · '+visible.length;
 $('machineName').textContent=m.name;
 $('angles').innerHTML='';
 const buttons=[];
 function activate(btn){buttons.forEach(b=>b.classList.toggle('on',b===btn))}
 for(const side of ['front','rear']){
  if(!m.shots[side])continue;
  const b=document.createElement('button');b.textContent=views[side];b.dataset.side=side;
  b.onclick=()=>{angle=side;activate(b);preview(m.shots[side].full,status(m)+' · '+views[side])};
  buttons.push(b);$('angles').append(b);
 }
 const first=buttons.find(b=>b.dataset.side===angle)||buttons[0];
 if(first)first.click();
 else{$('angles').textContent=status(m);preview(sprite(m),sprite(m)||'无图像资源',true)}
 $('spec').innerHTML='<code>'+esc(capture.id||m.mod+':'+m.id)+'</code>'+
 (Array.isArray(capture.size)?'<span>'+esc(capture.size.join(' × '))+' 格</span>':'')+
 (Number.isInteger(capture.count)?'<span>'+capture.count+' 个方块</span>':'')+
 (m.record?'<a href="'+url(m.record)+'" target="_blank">采集记录</a>':'');
 const warnings=Object.entries(m.missing);
 $('assets').innerHTML=(m.note?'<p class="muted">'+esc(m.note)+'</p>':'')+
 tiles('模型关联纹理',m.textures)+tiles('配套图与变体',m.variants)+
 '<h3>源文件</h3>'+links('结构模板',m.structures,true)+links('模型与材质',m.models,!m.textures.length)+links('动画描述',m.metadata)+
 (warnings.length?'<details><summary>原包未解析的引用 · '+warnings.length+'</summary>'+warnings.map(([n,v])=>'<p>'+esc(basename(n))+'</p><code style="overflow-wrap:anywhere">'+esc(v.join(' · '))+'</code>').join('')+'</details>':'')+
 links('同模组多方块标签',mod.multiblockTags)+links('其他模型',mod.supplementary?.models)+links('其他纹理',mod.supplementary?.textures)+
 '<code class="muted" style="overflow-wrap:anywhere">'+esc(mod.jar)+'</code>';
 $('assets').onclick=e=>{const b=e.target.closest('[data-file]');if(!b)return; activate(null);preview(b.dataset.file,b.dataset.file,true);$('detail').scrollTop=0};
 if(!$('detail').open)$('detail').showModal();
 $('detail').scrollTop=0;
}
$('grid').onclick=e=>{const b=e.target.closest('.card');if(b)show(Number(b.dataset.i))};
$('prev').onclick=()=>show(position-1);$('next').onclick=()=>show(position+1);
$('close').onclick=()=>$('detail').close();$('exit').onclick=()=>$('viewer').close();
$('large').onclick=()=>$('viewer').close();
document.addEventListener('keydown',e=>{
 if(!$('detail').open||$('viewer').open)return;
 if(e.key==='ArrowLeft'||e.key==='ArrowRight'){e.preventDefault();show(position+(e.key==='ArrowLeft'?-1:1))}
});
$('search').oninput=$('mod').onchange=$('kind').onchange=render;
$('reset').onclick=()=>{$('search').value=$('mod').value=$('kind').value='';render()};
render();
</script>
</html>
"""


def machine_sheet(root):
    """Pair the actual front and rear captures without embedding them in the mod."""
    from PIL import ImageDraw, ImageFont
    shots = root / 'screens/crust_to_cosmos'
    labels = [
        ('heavy_metal_press', '重型多工位冲压中心', 365, 468),
        ('precision_assembler', '高速精密蓝图装配线', 406, 481),
        ('universal_processor', '通用高压加工设施', 415, 474),
        ('hv_capacitor_bank', '大型工业蓄电站', 378, 465),
        ('ore_processor', '联合选矿冶炼厂', 400, 467),
    ]
    width, height = 576, 285
    font = Path('C:/Windows/Fonts/msyh.ttc')
    face = ImageFont.truetype(str(font),20) if font.exists() else ImageFont.load_default()
    out = Image.new('RGB',(2*width+36,(height+45)*len(labels)+12),'#192328')
    for i,(name,title,radius,cy) in enumerate(labels):
        y = i*(height+45)+12
        ImageDraw.Draw(out).text((14,y+3), title if font.exists() else name, font=face,fill='#e8d6ad')
        for j,side in enumerate(('front','rear')):
            path = shots / f'{name}-{side}.png'
            if not path.exists():
                return
            with Image.open(path) as src:
                dy = round(radius*height/width)
                rect = ((800-radius)*src.width/1600,(cy-dy)*src.height/900,
                        (800+radius)*src.width/1600,(cy+dy)*src.height/900)
                shot = src.crop(rect).resize((width,height), Image.Resampling.LANCZOS)
                out.paste(shot,(12+j*(width+12),y+33))
    out.save(root/'ctc-final.png')


def generate(root):
    data = catalog(root)
    machine_sheet(root)
    studies = {
        "ctc-final.png": "五台机器实拍", "ctc-controls.png": "操作界面", "press-live.png": "冲压满载",
        "ie-study/01-atlas.png": "原版图集坐标", "ie-study/02-corrections.png": "取样前后对照",
        "ie-study/regions.csv": "原版模型 UV", "ie-study/companion.csv": "本包逐面检查"
    }
    data["studies"] = {k: v for k, v in studies.items() if (root / k).is_file()}
    payload = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("<", r"\u003c")
    (root / "index.html").write_text(PAGE.replace("__CATALOG__", payload), encoding="utf-8")
    print(len(data["rows"]), "entries,", sum(len(m["shots"]) for m in data["rows"]), "screenshots")


if __name__ == "__main__":
    generate(ROOT)
