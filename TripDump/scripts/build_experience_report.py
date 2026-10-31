from pathlib import Path
import json, html, datetime
from reportlab.pdfgen import canvas
from reportlab.lib.colors import HexColor, white
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import Paragraph
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.utils import ImageReader

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'output/report'; ASSETS=OUT/'assets'; PDF=ROOT/'output/pdf/tripdump-experience-report.pdf'
PDF.parent.mkdir(parents=True,exist_ok=True)
pdfmetrics.registerFont(TTFont('CN','/System/Library/Fonts/Supplemental/Arial Unicode.ttf'))
W,H=842,595
INK='#213E35'; GREEN='#246750'; MUTED='#687970'; BG='#F7F8F2'; LINE='#DDE5DC'; GOLD='#B77244'
c=canvas.Canvas(str(PDF),pagesize=(W,H));c.setTitle('TripDump | 产品体验与场景测试报告');c.setAuthor('TripDump local development')
page=0
styles={}
for name,size,color,leading in [('body',11,INK,18),('small',9,MUTED,14),('label',9,GREEN,14),('title',27,INK,35),('sub',16,INK,24)]:
 styles[name]=ParagraphStyle(name,fontName='CN',fontSize=size,leading=leading,textColor=HexColor(color),wordWrap='CJK')
def text(x,y,w,txt,style='body'):
 p=Paragraph(txt,styles[style]);_,h=p.wrap(w,1000);p.drawOn(c,x,y-h);return y-h

def start(kicker,title,subtitle=''):
 global page
 page+=1;c.setFillColor(HexColor(BG));c.rect(0,0,W,H,fill=1,stroke=0)
 c.setFillColor(HexColor(INK));c.rect(0,H-7,W,7,fill=1,stroke=0)
 text(36,H-28,730,kicker,'label');text(36,H-52,770,title,'title')
 if subtitle:text(36,H-94,770,subtitle,'small')
 c.setStrokeColor(HexColor(LINE));c.line(36,33,W-36,33)
 text(36,25,660,'TRIPDUMP  /  本地验收报告  /  19 OCT 2026  /  Australia/Sydney','small')
 text(W-65,25,30,f'{page:02}','small')
def end():c.showPage()
def shot(file,x,y,w,h):
 img=ImageReader(str(ASSETS/file));iw,ih=img.getSize();scale=min(w/iw,h/ih);sw,sh=iw*scale,ih*scale
 c.setFillColor(white);c.roundRect(x-1,y-1,w+2,h+2,7,fill=1,stroke=0)
 c.drawImage(img,x+(w-sw)/2,y+(h-sh)/2,sw,sh)
def card(x,y,w,h,title,body):
 c.setFillColor(white);c.roundRect(x,y-h,w,h,8,fill=1,stroke=0)
 text(x+16,y-15,w-32,title,'sub');text(x+16,y-48,w-32,body,'body')
features=[
 ('01 / 从空白表单到可发现的目的地','先看见想去的地方，再开始计划。','01-atlas.jpg','Travel Atlas','32 个国家、65 个城市、130 个景点。按地区浏览，或用中文/英文搜索国家、城市和景点。','实测：输入“悉尼”，结果收敛到 Sydney；点击 Plan trip 自动带入国家、城市和真实封面。','新增 wow：旅行的起点变成可浏览的照片地图册。'),
 ('02 / 创建行程','热门可点选，自定义也保留。','02-create-picker.jpg','Destination picker','热门国家快捷选择、国家搜索下拉、联动城市照片卡。更换国家会清理不匹配城市，多城市行程支持城市建议。','实测：Australia 下显示 Sydney、Melbourne、Brisbane、Perth；完成日期和人数后创建行程。自定义村庄可输入并使用中性封面。','新增 wow：选择目的地就拥有正确的视觉封面，无需找图。'),
 ('03 / 从景点到可执行的一天','挑两个地方，就有一段时间安排。','03-saved-places.jpg','Discover & plan','“Pick a relaxed day” 选择热门景点，显示建议时长、开始/结束时间和 30 分钟间隔，审核后一次保存。','实测：悉尼歌剧院 09:00-10:30；海港大桥 11:00-12:30。保存后显示 In your trip，重复请求不会再插入。','新增 wow：照片选择直接变成真实行程。间隔只是规划缓冲，不是路线耗时。'),
 ('04 / 行程质量提醒','Trip Pulse 会指出哪里还需要决定。','05-pulse-conflict.jpg','Live trip checks','根据已保存数据计算活动数量、覆盖天数、待确认、冲突、缺失时间和过满日程；未知费用不视为免费。','实测：把大桥时间改为 09:30，检测到与歌剧院重叠；通过 Resolve in calendar 改回 11:00 后，冲突归零。','新增 wow：计划问题变成可操作的提醒，而不是让用户自己排查。'),
 ('05 / 日历与执行','一次修改，行程和日历同步。','04-calendar.jpg','Calendar','月视图、议程视图、分类筛选、活动编辑、确认状态及 .ics 导出。按目的地当地时间显示。','实测：4 个活动分布在 10 月 22、23 日；编辑大桥时间并确认后，右侧详情与行程同步。接口验证导出包含合法事件。','原有能力强化：从“想去”进入“哪天几点去”，并能带到常用日历。'),
 ('06 / AI 把想法变成结构','一段文字，得到两个可审核活动。','07-ai-results.jpg','GPT-6 Sol','默认使用 GPT-6 Sol，通过服务端 OpenAI 接口提取结构化活动；用户审核后再加入行程。','真实调用：第 2 天 14:00 植物园 60 分钟，15:30 麦考利夫人座椅 30 分钟。结果保留日期、时间、时长，并成功写入第 2 天。','已有 wow：自然语言减少手工录入。AI 费用、地点和建议仍需用户核实。'),
 ('07 / 团队共同出行','分账对到分，还款不重复计入消费。','10-budget.jpg','Shared expenses','成员邀请和 OWNER / EDITOR / VIEWER 权限。账本明确币种，同一账本不混加不同币种，避免伪汇率换算。','实测：A$100 三人分摊为 33.34 / 33.33 / 33.33。Sam 还给 Abdul 33.33 后，总消费仍为 100；净额为 +33.33 / 0 / -33.33。','修复：原算法少算 1 分；原还款累计进总消费；原界面币种标签不明确。'),
 ('08 / 出发前的一页简报','把计划收拢成可以带走的清单。','06-travel-brief.jpg','Travel brief','在 Discover 打开旅行简报，汇总旅伴、预算、每天活动、时间和状态，提供浏览器打印 / 保存 PDF。','实测：弹窗展示悉尼 3 人、4 个活动、每天顺序与状态；截图来自实际保存的数据。已验证预览，未操作系统打印机。','新增 wow：出发前不必逐个标签寻找信息。简报是本地私人预览。')
]
start('PRODUCT EXPERIENCE & ACCEPTANCE','从“我们应该去”到“我们这样去”。','TripDump 产品体验、已实现 wow 时刻、真实测试与截图报告')
text(36,453,745,'这个网站的主要功能：把旅行灵感、每日安排、地图、旅伴协作和费用集中到一个旅行工作区。它最有价值的链路是：发现目的地 → 整理想法 → 审核行程 → 一起执行。','sub')
card(36,355,242,127,'32 / 65 / 130','国家 / 城市 / 热门景点<br/>195 处图片引用，192 张独立实景照片。')
card(300,355,242,127,'136 + 14 + 19','Java 回归 / JS 测试 / API 场景<br/>全部通过，失败为 0。')
card(564,355,242,127,'4 个新增 wow','可视化目的地库、景点排一天、Trip Pulse、旅行简报。')
text(36,200,750,'典型用户场景','sub')
text(36,170,750,'想旅行但没目的地：看图挑国家和城市。<br/>已有一堆收藏：文字或图片灵感交给 AI，审核后形成活动。<br/>朋友一起出行：确认每天安排、查看地图、共同记账。<br/>临近出发：排除时间冲突，导出日历并打开旅行简报。')
end()
for kick,title,file,label,body,result,wow in features:
 start(kick,title)
 shot(file,36,124,570,321)
 text(625,449,181,label,'sub');y=text(625,413,181,body,'body')-17
 y=text(625,y,181,result,'body')-17
 text(36,95,770,wow,'body');end()
start('09 / 移动端与覆盖边界','手机能用，能力边界也清楚。')
shot('09-mobile-atlas.jpg',36,62,225,435)
text(292,457,506,'手机实测','sub')
text(292,425,506,'390 × 844 视口下，图库与底部导航正常排列；页面宽度为 390，无横向溢出。自定义目的地输入、国家快捷按钮和弹窗滚动正常。桌面视口为 1280 × 720。')
text(292,342,506,'这次没有夸大的能力','sub')
text(292,310,506,'• 当前图库每个城市精选 2 个景点，支持持续扩充，并非完整景点数据库。<br/>• 照片均有来源和实际许可证，192 个 URL 通过 HTTP 200 与图片 MIME 检查；没有声称逐张人工视觉审查。远程图片未来可能失效，页面有占位回退。<br/>• 景点访问时长、AI 费用和地图连线是规划辅助；没有实时门票、营业时间核验或路线交通优化。<br/>• 本轮未重新发送邮件验证码；沿用上一轮已验证的 Resend 登录接入。<br/>• 不涉及付款交易，分账只记录团队费用和已发生还款。','body')
end()
start('10 / 验收清单','测试结果与交付状态。','所有截图来自本地实际网站；测试账号和数据均为本地演示数据。')
rows=[('自动化回归','136 Java + 14 JavaScript','全部通过；日期、权限、AI 错误处理、封面、原子批量添加、分账等。'),('接口场景','19 / 19 通过','登录、catalog、封面、邀请、403 只读权限、去重、整批拒绝、ICS、100/3 和还款。'),('浏览器实测','14 条用户链路完成','登录、搜索、选城市、创建、保存、冲突、日历、AI、地图、分账、简报、自定义、手机、重启持久化。'),('照片资源','192 / 192 可访问','195 处照片引用；保留作者、来源、许可证、经纬度与中英文别名。'),('构建与运行','bootJar 成功 / 本地运行','http://localhost:8080；演示账号保留 Sydney, your way. 供直接体验。')]
y=452
for title,result,desc in rows:
 c.setFillColor(white);c.roundRect(36,y-68,770,68,6,fill=1,stroke=0)
 text(51,y-12,125,title,'sub');text(194,y-12,585,result,'body');text(194,y-34,585,desc,'small');y-=76
text(36,62,770,'测试产生的 API 临时行程 6、7 已清理。浏览器演示行程 5 保留，包含 3 位成员、4 个活动和可复核账本。','small');end()
start('11 / 资料与复现','资料可追溯，测试可重复。')
text(36,450,360,'本地运行与复现','sub')
text(36,416,360,'运行：bash run-local.sh<br/>Java 回归：JAVA_HOME=$(/usr/libexec/java_home -v 21) bash ./gradlew test bootJar<br/>JS：node --test src/test/js/*.test.*<br/>API：python3 scripts/smoke_scenarios.py<br/><br/>演示登录：abdul@example.com / Demo1234<br/>网站：http://localhost:8080<br/><br/>证据：output/report/api-results.json、unit-results.json、browser-results.json、demo-expense-evidence.json。<br/>图库与图片核验：docs/destination-library.md、docs/destination-photo-verification.json。','body')
text(430,450,376,'报告截图所用目的地照片来源','sub')
data=json.loads((ROOT/'src/main/resources/static/data/destinations.json').read_text());by={x['name']:x for x in data['cities']}
photos=[(name,by[name]['photo']) for name in ['Kyoto','Sydney','Melbourne','Brisbane','Perth']]+[(a['name'],a['photo']) for a in by['Sydney']['attractions']]
y=418
for name,p in photos:
 src=html.escape(p['sourceUrl'],quote=True);label=html.escape(name+' · '+p['credit']+' · '+p['license'])
 y=text(430,y,376,f'<link href="{src}" color="#246750">{label}</link>','small')-12
text(430,y-2,376,'照片来自 Wikimedia Commons / Wikipedia 文件页面；点击上方条目可访问作者与许可证页面。完整 195 处引用来源保留在图库 JSON 中。','small')
end();c.save()
print(PDF)
# A companion gallery keeps screenshots readable at their original size.
blocks=[]
for kick,title,file,label,body,result,wow in features:
 blocks.append(f'<section><small>{html.escape(kick)}</small><h2>{html.escape(title)}</h2><p>{html.escape(body)}</p><img src="assets/{file}" alt="{html.escape(label)}"><p>{html.escape(result)}</p><strong>{html.escape(wow)}</strong></section>')
(OUT/'index.html').write_text('''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>TripDump 体验与测试报告</title><style>body{background:#f7f8f2;color:#213e35;font:16px/1.8 system-ui,sans-serif;margin:0}main{max-width:1120px;margin:auto;padding:48px 24px}h1{font-size:40px;line-height:1.25}h2{font-size:28px}small{letter-spacing:.1em;color:#246750}section{background:white;margin:32px 0;padding:28px;border-radius:16px;border:1px solid #dde5dc}img{width:100%;height:auto;border-radius:8px;border:1px solid #dde5dc}a{color:#246750}.stats{display:flex;gap:25px;flex-wrap:wrap;font-size:22px}a:focus{outline:2px solid}</style><main><small>TRIPDUMP / 2026-10-19</small><h1>从“我们应该去”到“我们这样去”。</h1><p>把旅行灵感、每日安排、旅伴协作和费用集中到一次旅行的工作区。</p><div class="stats"><b>32 个国家</b><b>65 个城市</b><b>130 个景点</b><b>192 张独立实景照片</b></div><p><a href="../pdf/tripdump-experience-report.pdf">阅读完整 PDF 报告</a> · <a href="api-results.json">19 项接口场景证据</a> · <a href="browser-results.json">浏览器测试证据</a></p><p>136 项 Java、14 项 JS、19 项 API 场景全部通过。截图来自本地实测。首次登录使用演示账号即可体验已保留的三人悉尼行程。</p>'''+''.join(blocks)+'''<section><h2>手机布局</h2><img style="max-width:390px" src="assets/09-mobile-atlas.jpg" alt="390像素手机图库"><p>390 × 844 视口，页面无横向溢出。图库当前每城 2 个精选景点，支持自定义；景点时长与 AI 费用需用户核实，照片依赖外部图源。照片来源可在页面卡片和图库 JSON 中查看。</p></section></main></html>''')
