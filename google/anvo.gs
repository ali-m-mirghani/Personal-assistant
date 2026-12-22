// Anvo: Gmail, Calendar and Drive for your own Google account.
// 1) script.google.com > New project, paste this file.
// 2) Change SECRET to a long random text, and put the same text in Anvo's settings.
// 3) Deploy > New deployment > Web app: Execute as "Me", access "Anyone". Put the /exec link in Anvo.
// The link plus the secret gives access to your mail: keep both private.
const SECRET = 'CHANGE_ME';

function doPost(e) {
  let out;
  try {
    const r = JSON.parse(e.postData.contents);
    if (SECRET === 'CHANGE_ME' || SECRET.length < 16 || r.secret !== SECRET) out = { error: 'wrong secret' };
    else out = { text: run(r) };
  } catch (err) {
    out = { error: String(err) };
  }
  return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON);
}

function run(r) {
  if (r.action === 'mail_list') {
    return GmailApp.search(r.query || 'in:inbox', 0, 8).map(function (t) {
      const m = t.getMessages()[t.getMessageCount() - 1];
      return '• ' + m.getFrom() + '\n  ' + t.getFirstMessageSubject();
    }).join('\n');
  }
  if (r.action === 'mail_send') {
    GmailApp.sendEmail(r.to, r.subject, r.body);
    return '✓';
  }
  if (r.action === 'events') {
    const now = new Date();
    const end = new Date(now.getTime() + 7 * 24 * 3600 * 1000);
    return CalendarApp.getDefaultCalendar().getEvents(now, end).slice(0, 15).map(function (ev) {
      return Utilities.formatDate(ev.getStartTime(), Session.getScriptTimeZone(), 'yyyy-MM-dd HH:mm') + '  ' + ev.getTitle();
    }).join('\n');
  }
  if (r.action === 'event_add') {
    const p = r.start.split(/[- T:]/).map(Number);
    const start = new Date(p[0], p[1] - 1, p[2], p[3], p[4]);
    CalendarApp.getDefaultCalendar().createEvent(r.title, start, new Date(start.getTime() + 3600 * 1000));
    return '✓';
  }
  if (r.action === 'drive') {
    const files = DriveApp.searchFiles("title contains '" + r.query.replace(/['\\]/g, ' ') + "'");
    const out = [];
    while (files.hasNext() && out.length < 8) {
      const f = files.next();
      out.push('• ' + f.getName() + '\n  ' + f.getUrl());
    }
    return out.join('\n');
  }
  throw new Error('unknown action');
}
