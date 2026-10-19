#!/usr/bin/env python3
"""Rebuild the English Sprint 3 report and original-size screenshot gallery.

Run from any directory: python3 scripts/build_sprint3_report.py
Dependency: reportlab (and its normal Pillow dependency).
Uses PDF-standard Helvetica and Times fonts; no platform font paths are required.
Sources: docs/sprint3-delivery.md; output/sprint3/evidence; screenshot directories.
"""
from pathlib import Path
import html
import json
import shutil

from reportlab.pdfgen import canvas
from reportlab.lib.colors import HexColor, white
from reportlab.lib.pagesizes import A4, landscape
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.utils import ImageReader
from reportlab.platypus import Paragraph

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'output/sprint3'
SHOTS = OUT / 'screenshots'
PDF = ROOT / 'output/pdf/TRIPDUMP_SPRINT3.pdf'
PDF.parent.mkdir(parents=True, exist_ok=True)
SHOTS.mkdir(parents=True, exist_ok=True)
for source, target in [('07-ai-results.jpg', '08-ai-review.jpg'),
                       ('05-pulse-conflict.jpg', '09-pulse-conflict.jpg'),
                       ('09-mobile-atlas.jpg', '10-mobile-atlas.jpg'),
                       ('02-create-picker.jpg', '11-picker-choices.jpg'),
                       ('04-calendar.jpg', '12-calendar-detail.jpg'),
                       ('10-budget.jpg', '13-budget-detail.jpg')]:
    shutil.copyfile(ROOT / 'output/report/assets' / source, SHOTS / target)

verification = json.loads((OUT / 'evidence/verification-summary.json').read_text())
assert verification['java']['passed'] == 136 and verification['java']['failed'] == 0
assert verification['javascript']['passed'] == 14 and verification['api']['passed'] == 19
assert (ROOT / 'docs/sprint3-delivery.md').is_file(), 'Delivery source record is required.'

W, H = A4
M = 38
CW = W - 2 * M
INK = '#213E35'
GREEN = '#256650'
MUTED = '#64746C'
PAPER = '#F6F7F1'
LINE = '#DCE3D9'
PALE = '#E8EEDB'
GOLD = '#9A633E'
PAGE_COUNT = 17
c = canvas.Canvas(str(PDF), pagesize=A4, pageCompression=1)
c.setTitle('TripDump - Sprint 3 Final Report')
c.setAuthor('ELEC5619 Practical 02 Group 8')
c.setSubject('Sprint backlog, team contributions, implementation evidence and retrospective')
page = 0
styles = {}
for name, font, size, leading, color in [
    ('body', 'Helvetica', 9.25, 13.5, INK),
    ('small', 'Helvetica', 8, 11.4, MUTED),
    ('tiny', 'Helvetica', 7.2, 10, MUTED),
    ('caption', 'Helvetica', 8.2, 11.5, INK),
    ('label', 'Helvetica-Bold', 8, 11, GREEN),
    ('h2', 'Helvetica-Bold', 13, 17, INK),
    ('h3', 'Helvetica-Bold', 10, 13, INK),
    ('title', 'Times-Bold', 29, 32, INK),
    ('cover', 'Times-Bold', 45, 47, INK),
    ('white', 'Helvetica', 10.5, 15, '#FFFFFF'),
    ('whitebig', 'Times-Bold', 26, 29, '#FFFFFF'),
]:
    styles[name] = ParagraphStyle(name, fontName=font, fontSize=size, leading=leading,
                                 textColor=HexColor(color), spaceAfter=0)


def p(x, top, width, text, style='body'):
    paragraph = Paragraph(text, styles[style])
    _, height = paragraph.wrap(width, 1000)
    if top - height < 43:
        raise ValueError(f'Page {page}: text crosses footer at {top-height:.1f}: {text[:60]}')
    paragraph.drawOn(c, x, top - height)
    return top - height


def rect(x, top, width, height, fill=white, radius=8, stroke=False):
    c.setFillColor(HexColor(fill) if isinstance(fill, str) else fill)
    c.setStrokeColor(HexColor(LINE))
    c.roundRect(x, top-height, width, height, radius, fill=1, stroke=int(stroke))


def begin(kicker, title, subtitle=''):
    global page
    page += 1
    c.setFillColor(HexColor(PAPER))
    c.rect(0, 0, W, H, fill=1, stroke=0)
    c.setFillColor(HexColor(INK))
    c.rect(0, H-6, W, 6, fill=1, stroke=0)
    p(M, H-28, CW, kicker.upper(), 'label')
    bottom = p(M, H-51, CW, title, 'title')
    if subtitle:
        bottom = p(M, bottom-10, CW, subtitle, 'small')
    c.setStrokeColor(HexColor(LINE))
    c.line(M, 35, W-M, 35)
    c.setFillColor(HexColor(MUTED))
    c.setFont('Helvetica', 7)
    c.drawString(M, 23, 'TRIPDUMP  /  SPRINT 3  /  GROUP 8  /  19 OCTOBER 2026')
    c.drawRightString(W-M, 23, f'{page:02d} / {PAGE_COUNT}')
    return bottom - 19


def end():
    c.showPage()


def photo(file, x, top, width, maxheight=None):
    img = ImageReader(str(SHOTS / file))
    iw, ih = img.getSize()
    height = width * ih / iw
    if maxheight and height > maxheight:
        width = maxheight * iw / ih
        height = maxheight
    rect(x-1, top+1, width+2, height+2, stroke=True, radius=5)
    c.drawImage(img, x, top-height, width=width, height=height)
    return top-height


def rule(top):
    c.setStrokeColor(HexColor(LINE))
    c.line(M, top, W-M, top)


def card(x, top, width, height, title, body, fill='#FFFFFF'):
    rect(x, top, width, height, fill=fill)
    y = p(x+14, top-13, width-28, title, 'h3')
    return p(x+14, y-7, width-28, body, 'body')


def bullet_rows(items, top, width=CW, x=M, gap=9, style='body'):
    for title, body in items:
        top = p(x, top, width, f'<b>{title}</b> {body}', style) - gap
    return top


# 01 - Cover
y = begin('ELEC5619 / Object-Oriented Application Frameworks', 'Sprint 3<br/>Final Report')
p(M, y-3, CW, 'TripDump', 'cover')
p(M, y-64, CW, 'From scattered inspiration<br/>to a shared, actionable journey.', 'h2')
y = y-117
rect(M, y, CW, 82, fill=INK)
p(M+17, y-15, CW-34, 'Choose. Review. Plan. Go together.', 'whitebig')
p(M+17, y-48, CW-34, 'Practical 02 - Group 8  |  Evidence snapshot: 19 October 2026', 'white')
y -= 103
p(M, y, CW, 'Guopeng Tan (Tom)  /  Salma Alhusban  /  Abdulrahman Ababneh<br/>Harry Hehir  /  Harsh Mishra', 'body')
y -= 45
p(M, y, CW, '<b>Release:</b> sprint3 &nbsp;&nbsp; <b>Implementation commit:</b> c4d8d74<br/><b>Delivery:</b> source, local runtime, test evidence, English screenshots and this report.', 'small')
y -= 43
photo('01-trip-workspace.jpg', M, y, CW)
p(M, 84, CW, 'Assessment focus: prioritised backlog, evidenced contributions, retrospective and team Q&amp;A. The report documents a verified local release; it does not claim a hosted production deployment.', 'small')
end()

# 02 - Product outcome
y = begin('01 / Product increment', 'One journey, fewer handoffs.',
          'The sprint connects discovery, planning and collaboration into a coherent experience.')
y = p(M, y, CW, '<b>Product purpose.</b> TripDump helps friends turn saved ideas, text and images into a shared itinerary, organise activities by date, and understand who owes what. Its value is reducing the effort of moving between inspiration, separate notes, calendars and expense sheets.')-18
card(M, y, CW, 79, 'Progress from Sprint 2', 'The earlier prototype already provided shared trips, AI-assisted ideas, chat and an expense ledger. Sprint 3 adds the visual destination library, a reviewed day builder, a full calendar experience, Trip Pulse, a printable brief, clearer account access and regression protection.')
y -= 99
p(M, y, CW, 'Four moments that make the experience memorable', 'h2')
y -= 29
gutter=12; half=(CW-gutter)/2
card(M, y, half, 107, '01  Recognise the destination', 'Browse real photographs and searchable countries/cities. Selecting a destination also supplies its matching trip cover.')
card(M+half+gutter, y, half, 107, '02  Two places become a day', 'Select attractions, inspect timings and buffers, then add the reviewed set with one action. Repeat requests skip duplicates.')
y -= 119
card(M, y, half, 107, '03  The plan checks itself', 'Trip Pulse identifies overlapping activities, missing times, pending confirmation and unusually busy days.')
card(M+half+gutter, y, half, 107, '04  A plan you can carry', 'The private travel brief brings dates, travellers, budget and each day into one printable preview.')
y -= 128
p(M, y, CW, 'A concrete end-to-end story', 'h2'); y -= 26
y = p(M, y, CW, '<b>Discover Sydney</b> in the Atlas; create a trip with its real cover; choose the Opera House and Harbour Bridge; review the proposed day; check the calendar; add two AI-parsed ideas; split a shared lunch; open the travel brief.')-16
rect(M, y, CW, 67, fill=PALE)
p(M+14, y-12, CW-28, '<b>Catalogue:</b> 32 countries / 65 cities / 130 attractions.<br/><b>Photo evidence:</b> 195 attributed placements, 192 distinct photograph URLs.<br/>The catalogue contains two curated attractions per city; it is a starting point, not an exhaustive travel database.', 'body')
end()

# 03 and 04 - Whole-semester backlog
backlog = [
('TD01','P0','Requirements &amp; release','Map requirements to code and evidence; include setup, source and report; exclude secrets; identify the release in Git.','Salma / Guopeng','Package complete','Plan; delivery record; sprint3'),
('TD02','P0','Account access','A valid password or single-use code creates a rotated session; wrong/expired codes and excessive requests fail.','Harry','Verified locally','AuthController; LoginCodeService tests'),
('TD03','P0','Trip management','Known cities receive matching covers; custom places remain possible; invalid date ranges fail; only owners change settings.','Abdulrahman / Guopeng','Verified','TripDestinationTest; API; Fig. 2'),
('TD04','P0','Membership &amp; roles','Only the invite recipient can accept; nonmembers cannot read; viewers cannot write; owner-only settings stay protected.','Salma / Harry','Verified','Access tests; independent API sessions'),
('TD05','P0','Shared itinerary','Saved edits persist and stay consistent across itinerary/calendar; proposals remain distinct from confirmed activities.','Abdulrahman','Verified','CalendarStopEditingTest; browser run'),
('TD06','P0','Reviewable AI ideas','Return structured suggestions; review before adding; preserve the existing plan on provider failure; support image input.','Harry / Guopeng','Recorded scenarios pass','OpenAiServiceTest; real-call Fig. 7'),
('TD07','P0','Calendar &amp; export','Use stored dates; edit the same activity; ICS preserves duration/status and safely folds UTF-8 content.','Abdulrahman / Harsh','Verified','Calendar Java/JS/API tests; Fig. 5'),
('TD08','P0','Accurate shared expenses','A 100.00 three-way split retains every cent; reject invalid members/currencies; repayment must not inflate spending.','Harsh','Verified','26 ExpenseService tests; API; Fig. 9'),
('TD09','P0','Reproducible local setup','Pass isolated Java/JS checks; document Java 21 startup; persist local data; version examples rather than private secrets.','Harsh / Guopeng','Verified locally','Fresh build; run-local.sh; .env.example'),
('TD10','P1','Complete UI/UX refinement','Make key tasks discoverable on desktop; recorded 390 px phone viewport has no horizontal overflow.','Guopeng','Recorded viewports pass','English screenshot set; browser evidence'),
('TD11','P1','Visual destination discovery','Expose 32/65/130 catalogue entries; support aliases and custom input; retain photo source, credit and licence metadata.','Guopeng / Abdulrahman','Verified','DestinationServiceTest; API; Figs. 1-2'),
('TD12','P1','Reviewed day builder','Preview chosen attractions in order; add atomically; enforce trip/day/time limits; skip duplicates; deny viewer writes.','Abdulrahman / Harry','Verified','13 experience tests; API; Fig. 3'),
('TD13','P1','Trip Pulse &amp; travel brief','Flag a deliberate overlap and clear it after repair; show missing times; preview the current private trip summary.','Abdulrahman / Salma','Verified within limits','JS/browser checks; Figs. 6 and 8'),
('TD14','P1','Discussion &amp; voting','Scope chat to the trip; permitted members can vote/unvote. Focused final chat/vote UAT remains assigned.','Salma / Abdulrahman','Implemented; review open','VoteService; chat endpoints; friend tests'),
('TD15','P2','Hosted deployment','Choose a host, HTTPS, production database and secret policy; verify recovery before claiming a public release.','Harry / Salma','Pending','Local runtime only; Sprint 2 p.5'),
('TD16','P2','Advanced integrations','Define providers, costs and acceptance tests before implementing live availability, route optimisation or calendar sync.','Salma / Harry','Deferred stretch scope','Scope boundary; current ICS export'),
]


def backlog_page(rows, title, subtitle):
    y = begin('02 / Prioritised semester backlog', title, subtitle)
    y = p(M, y, CW, '<b>P0</b> core delivery &nbsp; <b>P1</b> experience improvement &nbsp; <b>P2</b> future scope. Owners are delivery/review responsibilities; IDs are local report IDs, not Jira issue keys.', 'small')-13
    for ident, priority, title, acceptance, owner, state, evidence in rows:
        rect(M, y, CW, 67, fill=white)
        p(M+10, y-9, 38, f'{ident}<br/>{priority}', 'label')
        x=M+56; tw=303
        p(x, y-8, tw, title, 'h3')
        p(x, y-24, tw, acceptance, 'small')
        p(M+369, y-9, CW-379, owner, 'label')
        p(M+369, y-32, CW-379, state, 'small')
        p(x, y-53, tw, 'Evidence: '+evidence, 'tiny')
        y-=74
    p(M, y-1, CW, 'Semester evolution: proposal and planning > interactive prototype > Spring Boot feature baseline > Sprint 3 integration and evidence. The complete traceability narrative is maintained in docs/sprint3-delivery.md.', 'tiny')
    end()


backlog_page(backlog[:8], 'Core delivery and acceptance.', 'The P0 backlog connects the semester requirements to specific, reviewable outcomes.')
backlog_page(backlog[8:], 'Experience and remaining scope.', 'Delivered work is distinguished from assigned review, future deployment and optional integrations.')

# 05 - Team contribution
y = begin('03 / Team contribution', 'Five people. Clear responsibility.',
          'Confirmed contributions and assigned release responsibilities are explicitly distinguished.')
y = p(M, y, CW, 'The requester confirms Guopeng\'s ownership of the whole UI/UX refinement and Harsh\'s unit/integration testing contribution. The remaining workstreams are allocated delivery and review responsibilities. The historical commits below provide complementary evidence of earlier work.', 'small')-16
members = [
('Guopeng Tan (Tom)','UI/UX optimisation and release integration','Confirmed UI ownership; assigned release coordination','Whole visual system; responsive workspace; destination picker and photo flow; discovery-to-itinerary experience; report/release integration.','1b213d2 - role plan; 2d84295 - Gantt chart'),
('Harsh Mishra','Unit/integration testing and quality review','Confirmed testing contribution; assigned final QA','Service and controller tests; access-control, dates, duplicate prevention and exact expense arithmetic; evidence and defect review.','b4db69a - unit/integration tests; 880d5ff - test correction'),
('Abdulrahman Ababneh','Interaction and calendar integration review','Assigned delivery/review responsibility','Create/edit flows, day preview, itinerary/calendar consistency, error states, phone navigation and frontend/API contracts.','5c3f291 - frontend demo; 6f2c16a - frontend styles'),
('Harry Hehir','Backend, AI and authentication review','Assigned delivery/review responsibility','Controller/service/persistence boundaries; structured AI and failure paths; sessions, email codes, permissions and validation.','e1a1d9b - Spring Boot; 801d474 / dd49fe9 - application workflows'),
('Salma Alhusban','Product acceptance and project coordination','Assigned delivery/review responsibility','Backlog/evidence mapping, membership acceptance, demonstration narrative, retrospective actions and final team confirmation.','37cd495 / ca8d528 - project README and documentation'),
]
for name, role, basis, scope, history in members:
    rect(M, y, CW, 100, fill=white)
    p(M+13, y-11, CW-26, name, 'h2')
    p(M+13, y-32, CW-26, role, 'label')
    p(M+13, y-48, CW-26, scope, 'body')
    p(M+13, y-78, CW-26, basis+'. Historical evidence: '+history+'.', 'tiny')
    y -= 110
p(M, y, CW, 'Full historical hashes, the responsibility basis and the source roster are recorded in docs/sprint3-delivery.md. The implemented Sprint 3 increment is committed as c4d8d74 on sprint3.', 'small')
end()

# 06 - Technical design
y = begin('04 / Design and non-functional quality', 'A small, layered application.',
          'Spring Boot and persistent domain data support a shared interface without separate copies of the plan.')
layers = [('Browser','HTML / CSS / JavaScript; destination selection, AI review, itinerary, calendar and budget'),
          ('Controllers','HTTP routes and DTOs; request validation and authenticated session context'),
          ('Services','Trip rules, starter-pack transactions, provider adapters, code login and exact expense allocation'),
          ('Persistence','JPA repositories and entities; local persistent H2, with PostgreSQL configuration available')]
for i,(title,body) in enumerate(layers):
    rect(M, y, CW, 47, fill=INK if i==0 else white)
    p(M+13, y-10, 80, title, 'white' if i==0 else 'h3')
    p(M+104, y-10, CW-117, body, 'white' if i==0 else 'body')
    y-=54
y-=3
y=bullet_rows([
('OOP and separation of responsibilities.', 'Controllers handle transport, services enforce domain rules, repositories handle persistence, and entities model trips, members and activities. Constructor injection makes collaborators replaceable in tests.'),
('One activity, multiple views.', 'Itinerary and calendar read and edit the same persisted stop. The day builder validates its whole request before saving; stable destination/attraction IDs prevent duplicate insertion.'),
('Reviewable AI.', 'The server calls the configured provider, validates structured output and returns suggestions for review. GPT-6 Sol is the default; external errors remain visible and do not erase a valid existing plan.'),
('Exact money.', 'Amounts use decimal arithmetic with deterministic remainder allocation. A repayment changes member balances while remaining separate from spending totals. A ledger does not silently mix currencies.'),
],y,gap=12)
rule(y+3); y-=13
p(M,y,CW,'Authentication and access control','h2');y-=25
y=p(M,y,CW,'The implementation uses <b>server-side HTTP sessions</b>, BCrypt password hashes, session-ID rotation on login and membership/role enforcement. Email codes are single-use, expire after 10 minutes and have resend/attempt limits. This corrects Sprint 2\'s JWT description; the current application is not a stateless JWT implementation.')-13
rect(M,y,CW,76,fill=PALE)
p(M+13,y-11,CW-26,'<b>Local-release boundaries.</b> Secrets stay in ignored server configuration. OTP challenges currently live in process memory. A hosted release still needs reviewed HTTPS/cookie and CSRF settings, durable/shared login-code state, production database policy and recovery verification. Remote AI, email and photos remain external dependencies.','small')
end()

# 07-10 - Two full-width screenshots per evidence page
figures = []


def landscape_evidence(kicker,title,filename,label,caption,provenance):
    global W,H,CW,page
    W,H=landscape(A4); CW=W-2*M
    c.setPageSize((W,H)); page+=1
    c.setFillColor(HexColor(PAPER)); c.rect(0,0,W,H,fill=1,stroke=0)
    c.setFillColor(HexColor(INK)); c.rect(0,H-6,W,6,fill=1,stroke=0)
    p(M,H-19,CW,kicker.upper(),'label')
    title_style=ParagraphStyle('landscape-title',parent=styles['title'],fontSize=23,leading=25)
    q=Paragraph(title,title_style); _,qh=q.wrap(CW,100);q.drawOn(c,M,H-38-qh)
    img_width=730; x=(W-img_width)/2
    bottom=photo(filename,x,H-81,img_width)
    yy=p(M,bottom-8,CW,f'<b>{label}</b> {caption}','caption')-4
    p(M,yy,CW,provenance,'tiny')
    c.setStrokeColor(HexColor(LINE));c.line(M,31,W-M,31)
    c.setFillColor(HexColor(MUTED));c.setFont('Helvetica',7)
    c.drawString(M,20,'TRIPDUMP / SPRINT 3 / GROUP 8 / 19 OCTOBER 2026')
    c.drawRightString(W-M,20,f'{page:02d} / {PAGE_COUNT}')
    c.showPage()
    W,H=A4; CW=W-2*M;c.setPageSize((W,H))


def screenshot_pair(kicker,title,subtitle,first,second):
    # The PDF gives each core capture a landscape page. All supplementary captures
    # remain in the original-resolution gallery with the same figure references.
    filename,label,caption,provenance=first
    landscape_evidence(kicker,title,filename,label,caption,provenance)
    if second[1].startswith(('Figure 2.', 'Figure 6.', 'Figure 8.')):
        extra_titles = {'Figure 2.': 'Choose a city from real photographs.',
                        'Figure 6.': 'The whole trip, ready to carry.',
                        'Figure 8.': 'Turn a scheduling clash into an action.'}
        extra_title=next(value for key,value in extra_titles.items() if second[1].startswith(key))
        landscape_evidence(kicker,extra_title,*second)
    figures.extend([first,second])


screenshot_pair('05 / English product evidence','Discover first. Then create.',
    'Visual selection removes the blank-form barrier while preserving custom destinations.',
    ('05-travel-atlas.jpg','Figure 1. Travel Atlas.','Search countries, cities and landmarks, or browse by region. Real photographs make destinations recognisable; source credits remain visible.','Fresh desktop capture, 19 October 2026. Catalogue: 32 countries, 65 cities, 130 attractions.'),
    ('11-picker-choices.jpg','Figure 2. Destination-aware creation.','Country chips and matching photo cards make popular cities selectable while preserving custom entries and multi-city stops.','Earlier same-day capture, included at original resolution in the gallery.'))

screenshot_pair('06 / English product evidence','From places to a shared plan.',
    'The user sees the proposed day before it changes the itinerary.',
    ('07-day-preview.jpg','Figure 3. Two reviewed places.','The Tokyo preview orders Senso-ji and Tokyo Skytree with visit durations and 30-minute planning buffers. The explicit add button preserves user control.','Fresh preview only; not saved. Buffers are not travel-time estimates. Atomic saving and duplicate prevention pass API tests.'),
    ('01-trip-workspace.jpg','Figure 4. A coherent trip workspace.','Sydney, your way contains three travellers and four saved activities. Discovery, inspiration, itinerary, calendar, people and expenses share one trip context.','Fresh capture of the retained local Sydney demonstration trip. This is separate from the unsaved Tokyo preview above.'))

screenshot_pair('07 / English product evidence','See the dates. Carry the details.',
    'Calendar and brief use the same saved itinerary rather than separate copies.',
    ('12-calendar-detail.jpg','Figure 5. Calendar workspace.','Saved activities appear on 22 and 23 October. The selected day exposes times, confirmation status and editing actions.','Earlier same-day detail capture. Fresh API checks confirm exact dates, two exported events and UTF-8 ICS line folding.'),
    ('02-travel-brief.jpg','Figure 6. Private travel brief.','The preview summarises travellers, budget and ordered daily activities, with a print/save action for a portable copy.','Fresh preview capture. No physical printing or operating-system PDF export is claimed.'))

screenshot_pair('08 / English product evidence','AI proposes. The traveller decides.',
    'Automation is most useful when its output remains visible, reviewable and correctable.',
    ('08-ai-review.jpg','Figure 7. Real GPT-6 Sol result.','A text idea produced two reviewable activities: Royal Botanic Garden and Mrs Macquarie\'s Chair, with the requested day, times and durations.','Earlier same-day provider/browser check, reused as evidence. The fresh automated suite uses controlled fixtures and makes no AI call.'),
    ('09-pulse-conflict.jpg','Figure 8. An actionable conflict.','A deliberately overlapping Harbour Bridge visit triggers Trip Pulse. In the recorded browser scenario, moving it back to 11:00 clears the conflict.','Earlier same-day browser scenario. This screenshot intentionally shows the temporary conflict; the retained demo has the repaired schedule.'))

# 11 - Financial evidence; mobile remains available in the gallery.
landscape_evidence('09 / English product evidence','Precise balances after repayment.',
    '13-budget-detail.jpg','Figure 9. A shared ledger that keeps every cent.',
    'Travel spending stays AUD 100.00. Sam is settled; Abdul is owed AUD 33.33 and Maya owes AUD 33.33.',
    'Earlier same-day full-ledger capture. The fresh API run independently verifies exact shares and repayment semantics.')
figures.append(('13-budget-detail.jpg','Figure 9. Shared expenses after repayment.',
                'AUD 100.00 remains the spending total; Sam is settled after repayment.',
                'Earlier same-day full-ledger capture; fresh API evidence independently verifies the arithmetic.'))
figures.append(('10-mobile-atlas.jpg','Figure 10. Mobile discovery.',
                '390 x 844 viewport with no horizontal overflow in the recorded check.',
                'Earlier same-day browser run; not a fresh mobile rerun.'))

# 12 - Verification
y=begin('10 / Verification and acceptance','Evidence beyond the screenshots.',
        'Fresh automated verification completed at 18:15 AEDT on 19 October 2026.')
metric_w=(CW-24)/3
for i,(number,label) in enumerate([('136','Java tests / 15 suites'),('14','JavaScript tests / 2 files'),('19','API scenarios incl. cleanup')]):
    rect(M+i*(metric_w+12),y,metric_w,70,fill=INK)
    p(M+i*(metric_w+12)+13,y-10,metric_w-26,number,'whitebig')
    p(M+i*(metric_w+12)+13,y-43,metric_w-26,label,'white')
y-=84
y=p(M,y,CW,'<b>Result:</b> zero failures. Java execution was forced with <font name="Courier">test bootJar --rerun-tasks</font>; all seven Gradle tasks executed and the executable JAR was produced. JavaScript tests ran in Australia/Sydney time. The API total comprises 17 functional/security scenarios and two cleanup checks.','body')-17
p(M,y,CW,'Representative acceptance scenarios','h2');y-=25
uat=[
('UAT-01 / TD03, TD11','Authenticated owner; select Sydney, then create a separate custom place.','Sydney receives its catalogue photo and attribution; the custom place receives a neutral cover.','Both passed; isolated trips removed.'),
('UAT-02 / TD04','Independent owner/editor/viewer sessions; accept local invitations and attempt unauthorised actions.','Wrong recipient and nonmembers receive 403; viewers can read, but cannot add/edit activities or expenses.','Expected status codes observed.'),
('UAT-03 / TD12','Three-day Sydney trip; add invalid, valid and repeated attraction sets.','Invalid set adds nothing; editor adds two valid stops; repeating the set adds zero and skips two.','Atomicity, boundaries and deduplication passed.'),
('UAT-04 / TD07','Two dated activities; export as a viewer.','ICS contains two events, exact start time, CRLF boundaries and UTF-8 lines folded at 75 bytes.','Calendar export passed.'),
('UAT-05 / TD08','Three members; record AUD 100 lunch, then one repayment.','Shares sum to 100.00; net sum is zero; repayment settles the payer without raising trip spending.','33.34 / 33.33 / 33.33; spending stays 100.00.'),
]
for label,steps,expected,actual in uat:
    rect(M,y,CW,78,fill=white)
    p(M+11,y-9,110,label,'label')
    p(M+126,y-8,CW-138,f'<b>Given / action:</b> {steps}<br/><b>Expected:</b> {expected}<br/><b>Actual:</b> {actual}','small')
    y-=86
y=p(M,y,CW,'<b>Independent package check:</b> the built JAR started in an empty temporary directory with Java 21, fresh H2 and no API keys. Health became UP in 4.98 s; demo login and the packaged 65-city catalogue passed. This tests package startup, not a fresh clone or dependency download.','small')-11
p(M,y,CW,'<b>Limits:</b> no load test or penetration test is claimed. The fresh API run sent no emails and made no AI requests. Earlier browser evidence records 14 scenarios; chat/voting are implemented but their focused final UAT remains assigned. Machine-readable results and individual test names are in output/sprint3/evidence/.','small')
end()

# 13 - Retrospective
y=begin('11 / Sprint retrospective','Keep the gains. Close the gaps.',
        'The retrospective connects observed successes and challenges with owned improvement actions.')
y=bullet_rows([
('A complete journey is now demonstrable.', 'Visual discovery, a reviewed day, shared dates, conflict feedback and expenses form one continuous user story.'),
('Configuration friction has a practical resolution.', 'A Java 21 launcher, example environment configuration and persistent local H2 reduce the setup differences highlighted in Sprint 2.'),
('Regression protection targets real failure modes.', 'Independent roles, overnight events, malformed AI output, duplicate insertion and smallest-unit arithmetic are checked explicitly.'),
('AI preserves user control.', 'Suggestions are reviewed before saving, while clear failure paths preserve the existing plan.'),
],y,gap=10)
y-=7
p(M,y,CW,'Concrete improvement actions','h2');y-=27
actions=[
('Before assessment','Salma','Reconcile the report snapshot with the real Jira board; obtain each member\'s contribution/review confirmation.','Assigned before submission; the report is the current evidence snapshot.'),
('Before assessment','Abdulrahman / Salma','Run focused chat/voting UAT and the shared demonstration; log actual results against TD14.','Implemented feature; focused final acceptance remains open.'),
('Before assessment','Guopeng / Harsh','Repeat startup on a fresh machine, then review keyboard focus, form errors and phone navigation.','Local startup and recorded viewports pass; expanded review assigned.'),
('Next iteration','Harry','Review hosted HTTPS/cookies/CSRF configuration, shared OTP storage, provider failure handling and database recovery.','Production readiness work proposed; local release only.'),
('Next iteration','Guopeng / Harry','Consider photo caching and expand destination depth only with source/credit/licence verification.','Remote images work in recorded checks; two attractions per city today.'),
('After prioritisation','Salma / Harry','Evaluate deployment and advanced providers against scope, cost and measurable acceptance criteria.','TD15 pending; TD16 deferred. No live booking or sync claim.'),
]
for when,owner,action,state in actions:
    rect(M,y,CW,64,fill=white)
    p(M+11,y-9,110,when+'<br/>'+owner,'label')
    p(M+128,y-8,CW-140,action,'body')
    p(M+128,y-42,CW-140,state,'tiny')
    y-=72
p(M,y,CW,'Planning buffers are not route estimates; AI prices/details require review; photos depend on external hosts. The travel brief is private and printable, ICS is an export rather than live sync, and expense tracking does not process payments.','small')
end()

# 14 - Reproduction, demonstration and references
y=begin('12 / Reproduction and references','Ready to demonstrate and explain.',
        'Implementation commit c4d8d74 is on sprint3; report and evidence are packaged alongside the code.')
left=(CW-20)/2; rightx=M+left+20
p(M,y,left,'Run locally','h2')
p(rightx,y,left,'Suggested demo sequence','h2')
lefty=p(M,y-27,left,'1. Install Java 21 and enter the TripDump directory.<br/>2. Copy .env.example to .env and configure private provider values when required.<br/>3. Run <font name="Courier">bash run-local.sh</font>.<br/>4. Open <b>http://localhost:8080</b>.','body')-12
lefty=p(M,lefty,left,'Seeded local demo account:<br/><b>abdul@example.com / Demo1234</b><br/>The current demonstration machine retains the Sydney trip. A fresh database seeds Tokyo, Athens and Adelaide; create Sydney through the Atlas.','small')-13
lefty=p(M,lefty,left,'Reproduce verification:<br/><font name="Courier">bash ./gradlew test bootJar</font><br/><font name="Courier">node --test src/test/js/*.cjs</font><br/><font name="Courier">python3 scripts/smoke_scenarios.py</font><br/>Set JAVA_HOME to Java 21 if necessary. The API script requires the local server.','small')
righty=bullet_rows([
('1. Discover.', 'Browse the Atlas and select a city; explain custom entry and cover provenance.'),
('2. Plan.', 'Preview two attractions; explain atomic saving and the review step.'),
('3. Inspect.', 'Open calendar, Pulse and brief; explain shared persisted data.'),
('4. Collaborate.', 'Show roles and expense balances; explain exact cents and repayment.'),
('5. Defend.', 'Use the evidence bundle to explain validation, trade-offs and remaining work.'),
],y-27,width=left,x=rightx,gap=9,style='small')
y=min(lefty,righty)-23
rule(y+8)
p(M,y,CW,'Assessment alignment and source notes','h2');y-=26
refs=[
('<b>[1] ELEC5619-Lab9.pdf, pp. 1-2.</b> Sprint 3 is assessed in Week 11: backlog 0.5, contribution evidence 0.5, retrospective 0.5, tutor Q&amp;A 1.0. Page 7 supplies the UAT structure used here.'),
('<b>[2] ELEC5619-Lab7 (1).pdf, pp. 3-4.</b> Repeats Sprint 3 requirements and a two-week sprint. No report page/word limit or screenshot count is specified. The scoring-table subheading retains a Sprint 2 typo.'),
('<b>[3] TRIPDUMP_SPRINT2 (1).pdf.</b> Pages 1-3 provide the previous requirements baseline; pp. 4-5 show the historical Jira state; p. 6 records the retrospective. Old Jira screenshots are not current Sprint 3 status evidence.'),
('<b>[4] ELEC5619-Lab5 (1).pdf, pp. 3-7; Lab6 (1).pdf, pp. 4-5.</b> Layered persistence and proposal guidance inform the design narrative. The 10-minute / two-functional / two-non-functional demo constraints belong to Sprint 2, not this Sprint 3 rubric.'),
('<b>[5] Repository evidence.</b> docs/sprint3-delivery.md contains the complete backlog, responsibility basis and real historical commit references. output/sprint3/evidence/ contains fresh Java, JS and API results. output/report/browser-results.json records the earlier same-day browser and live-model checks.'),
('<b>[6] Photography and screenshots.</b> The catalogue JSON preserves source URLs, creators and licences. docs/destination-photo-verification.json records 192 successful remote image checks; this is not a full manual visual audit. Figures use real local UI captures. The original-size gallery contains every evidence figure plus the phone layout (Fig. 10). Screenshots embedded in the PDF remain high resolution.'),
]
for item in refs:
    y=p(M,y,CW,item,'small')-10
p(M,y-3,CW,'Q&amp;A leads: Guopeng - UX and setup; Abdulrahman - interaction and calendar contracts; Harry - architecture, AI and security; Harsh - tests and financial logic; Salma - priorities, acceptance and retrospective. Every member should understand the complete system.','small')
end()
assert page == PAGE_COUNT
c.save()

# Original-resolution English evidence companion; kept portable with relative paths.
blocks=[]
for filename,label,caption,provenance in figures:
    blocks.append(f'<section><h2>{html.escape(label)}</h2><p>{html.escape(caption)}</p>'
                  f'<a href="screenshots/{filename}"><img src="screenshots/{filename}" alt="{html.escape(label)}" loading="lazy"></a>'
                  f'<p class="source">{html.escape(provenance)}</p></section>')
gallery='''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>TripDump - Sprint 3 Evidence Gallery</title><style>
body{margin:0;background:#f6f7f1;color:#213e35;font:16px/1.65 system-ui,sans-serif}main{max-width:1280px;margin:auto;padding:48px 24px}
h1{font:700 44px/1.12 Georgia,serif}h2{font-size:23px}section{padding:24px;background:white;border:1px solid #dce3d9;border-radius:12px;margin:28px 0}
img{display:block;width:100%;height:auto;border-radius:6px;border:1px solid #dce3d9}img[alt*="Mobile"]{max-width:390px}a{color:#256650}.source{color:#64746c;font-size:14px}.tag{font-weight:700;letter-spacing:.12em;font-size:12px}a:focus{outline:3px solid #9a633e}
</style><main><div class="tag">ELEC5619 / PRACTICAL 02 / GROUP 8 / 19 OCTOBER 2026</div>
<h1>TripDump: Sprint 3 evidence gallery</h1><p>Original-resolution English screenshots from the local application. Each caption identifies fresh and earlier same-day evidence.</p>
<p><a href="../pdf/TRIPDUMP_SPRINT3.pdf">Read the final report</a> &middot; <a href="evidence/verification-summary.json">Fresh verification summary</a> &middot; <a href="evidence/api-scenarios.json">API evidence</a></p>
<p>136 Java tests, 14 JavaScript tests and 19 API scenarios passed. The API total includes two cleanup checks. The earlier same-day browser run contains the real GPT-6 Sol interaction and mobile check.</p>'''+''.join(blocks)+'''</main></html>'''
(OUT/'index.html').write_text(gallery,encoding='utf-8')
print(PDF)
print(OUT/'index.html')
