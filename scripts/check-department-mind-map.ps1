$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $preview = Join-Path $repo 'tmp/department-mind-map-check.html'
    & node scripts/check-department-report.mjs $preview
    if ($LASTEXITCODE -ne 0) { throw 'Report HTML checks failed' }
    & agent-browser --session crm-mind-map-test open ([Uri]$preview).AbsoluteUri
    if ($LASTEXITCODE -ne 0) { throw 'Browser failed to open' }
    & agent-browser --session crm-mind-map-test set viewport 1920 1080
    $check = @'
(async () => {
  const assert = (value, message) => { if (!value) throw new Error(message); };
  const nav = text => [...document.querySelectorAll('nav button')].find(button => button.textContent === text).click();
  const roots = () => [...(document.querySelector('.mind-root > ul')?.children || [])];
  const rootAdd = () => document.querySelector('.mind-root > .mind-node .mind-add');
  const input = item => item.querySelector('.mind-topic');
  const edit = (editor, text) => { editor.focus(); editor.innerText = text; editor.dispatchEvent(new Event('input', { bubbles: true })); };
  const press = (editor, key, isComposing = false) => editor.dispatchEvent(new KeyboardEvent('keydown', { key, isComposing, ctrlKey: key === 'Delete', bubbles: true, cancelable: true }));
  const chapters = [...document.querySelectorAll('.overview .chapter')];
  assert(chapters.length === 4 && chapters[0].querySelector('.name').innerText === '其他', 'Other comes first in the four-module overview');
  assert(new Set(chapters.map(chapter => chapter.getBoundingClientRect().top)).size === 1, 'All four modules share one row');
  nav('经营数据');
  const centered = () => [...document.querySelectorAll('td.center')].every(cell => getComputedStyle(cell).textAlign === 'center');
  const amountHeader = [...document.querySelectorAll('th')].find(cell => cell.textContent === '预测维护金额');
  assert(amountHeader && getComputedStyle(amountHeader).textAlign === 'center' && centered(), 'Forecast amounts are centered');
  const forecastCard = amountHeader.closest('.report-card');
  forecastCard.querySelector('.drill').click();
  assert(document.querySelector('#drawer').open && document.querySelectorAll('#detail td.center').length > 0 && centered(), 'Drilldown amount columns are centered');
  document.querySelector('#close').click();
  nav('市场工作');
  const outputHeader = [...document.querySelectorAll('th')].find(cell => cell.textContent === '产出（万元）');
  assert(outputHeader && getComputedStyle(outputHeader).textAlign === 'center' && centered(), 'Lead expected output is centered');
  nav('其他');
  assert(!document.querySelector('input'), 'Topics use multiline editors');
  const title = document.querySelector('.mind-root > .mind-node .mind-topic');
  assert(title, 'Render a central module topic');
  await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
  const card = document.querySelector('.mind-card').getBoundingClientRect();
  assert(card.width > innerWidth * .9 && card.left >= 20 && innerWidth - card.right >= 20 && innerHeight - card.bottom >= 20, 'Canvas fills the viewport with margins on every side');
  assert(roots().every(item => getComputedStyle(item.querySelector('.mind-node')).backgroundColor === 'rgb(196, 213, 255)'), 'All second-level topics use the reference pale blue');
  const pause = () => new Promise(resolve => setTimeout(resolve, 20));
  const paste = async (editor, text, blobs = [], html = '') => {
    const clipboard = new DataTransfer();
    clipboard.setData('text/plain', text);
    if (html) clipboard.setData('text/html', html);
    blobs.forEach((blob, i) => clipboard.items.add(new File([blob], 'image-' + i + '.png', { type: blob.type })));
    editor.focus();
    const range = document.createRange(); range.selectNodeContents(editor); range.collapse(false); const selection = window.getSelection(); selection.removeAllRanges(); selection.addRange(range);
    const event = new ClipboardEvent('paste', { clipboardData: clipboard, bubbles: true, cancelable: true });
    editor.dispatchEvent(event);
    // Synthetic paste has no browser default action; emulate only the native text insertion.
    if (!event.defaultPrevented) {
      document.execCommand('insertText', false, text);
      editor.dispatchEvent(new Event('input', { bubbles: true }));
    }
    for (let i = 0; i < 200 && document.querySelector('#mind-save-status').textContent === '正在处理图片…' && !document.querySelector('#mind-save-status').hidden; i++) await pause();
    await new Promise(resolve => requestAnimationFrame(resolve));
  };
  const canvas = document.createElement('canvas');
  canvas.width = 900; canvas.height = 400;
  const context = canvas.getContext('2d');
  const pixels = context.createImageData(900, 400);
  for (let i = 0; i < pixels.data.length; i++) pixels.data[i] = i % 4 === 3 ? 255 : (i * 31 + (i >> 8)) % 256;
  context.putImageData(pixels, 0, 0);
  const image = await new Promise(resolve => canvas.toBlob(resolve));
  for (const editor of [title, input(roots()[0])]) {
    await paste(editor, '', [image]);
    assert(editor.parentElement.querySelector('img')?.naturalWidth === 900, 'Paste images into central and primary topics');
    editor.parentElement.querySelector('.mind-image-remove').click();
    assert(!editor.parentElement.querySelector('img'), 'Remove an image without deleting its topic');
  }
  assert(document.querySelector('.mind-help-popover').hidden && document.querySelector('#mind-save-status').hidden, 'Keep help and routine status hidden');
  const help = document.querySelector('.mind-help');
  help.dispatchEvent(new MouseEvent('mouseenter'));
  assert(!document.querySelector('.mind-help-popover').hidden, 'Hover shows help');
  help.dispatchEvent(new MouseEvent('mouseleave'));
  assert(document.querySelector('.mind-help-popover').hidden, 'Leaving hides help');
  document.querySelector('.mind-help-button').click();
  assert(!document.querySelector('.mind-help-popover').hidden, 'Click opens help');
  help.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
  assert(document.querySelector('.mind-help-popover').hidden, 'Escape closes help');
  edit(title, '团队计划');
  assert(document.querySelector('nav button:nth-child(2)').textContent === '团队计划', 'Rename module and navigation together');
  document.querySelector('.mind-root > .mind-node .mind-toggle').click();
  assert(document.querySelector('.mind-root > ul').hidden, 'Central topic collapses all branches');
  document.querySelector('.mind-root > .mind-node .mind-toggle').click();
  assert(roots().length === 3, 'Start with exactly three topics');
  edit(input(roots()[0]), '工作进展');
  press(document.activeElement, 'Enter', true);
  assert(roots().length === 3, 'Chinese composition Enter must not add a topic');
  for (const title of ['重点项目', '客户沟通', '本周复盘']) {
    press(document.activeElement, 'Enter');
    assert(document.activeElement.matches('.mind-topic') && document.activeElement.innerText === '', 'Focus new sibling');
    edit(document.activeElement, title);
  }
  assert(roots().length === 6, 'Support more than five main topics');
  roots()[0].querySelector('.mind-add').click();
  edit(document.activeElement, '项目一');
  for (let i = 2; i <= 6; i++) {
    press(document.activeElement, 'Enter');
    edit(document.activeElement, '项目' + i);
  }
  assert(roots()[0].querySelector('ul').children.length === 6, 'Support more than five child topics');
  roots()[0].querySelector('.mind-toggle').click();
  roots()[0].querySelector('.mind-add').click();
  assert(!roots()[0].querySelector('ul').hidden && document.activeElement.innerText === '', 'Adding to a collapsed topic reveals its new child');
  press(document.activeElement, 'Delete');
  roots()[0].querySelector(':scope > ul > li > .mind-node .mind-add').click();
  edit(document.activeElement, '下一步安排');
  assert(roots()[0].querySelector(':scope > ul > li > ul .mind-topic').innerText === '下一步安排', 'Support nested children');
  press(document.activeElement, 'Delete');
  assert(!roots()[0].querySelector(':scope > ul > li > ul'), 'Delete selected child');
  assert(document.activeElement.innerText === '项目一', 'Focus parent after last child deletion');
  roots()[0].querySelector(':scope > ul > li > .mind-node .mind-add').click();
  edit(document.activeElement, '随父节点删除');
  press(input(roots()[0]), 'Delete');
  assert(roots().length === 5 && !roots()[0].querySelector('ul'), 'Deleting parent removes its subtree');
  rootAdd().click();
  assert(roots().length === 6 && document.activeElement.innerText === '', 'Central topic adds another main topic');
  const richEditor = input(roots()[1]);
  const shortSize = richEditor.getBoundingClientRect();
  const richText = '\n' + '多行汇报文字自动换行，不应被固定高度裁切。'.repeat(12) + '\n第二段内容';
  await paste(richEditor, richText, [image]);
  const richBox = richEditor.parentElement;
  assert(richEditor.innerText.endsWith(richText) && richEditor.getBoundingClientRect().height > shortSize.height && richEditor.getBoundingClientRect().width > shortSize.width, 'Text paste expands the node in both directions');
  assert(richEditor.scrollHeight <= richEditor.clientHeight + 2, 'Long text remains fully visible');
  assert(richEditor.contains(richBox.querySelector('img')) && richEditor.getBoundingClientRect().height >= richBox.querySelector('img').getBoundingClientRect().height, 'Text and image share the same editable region');
  assert(richBox.querySelector('img').naturalWidth === 900, 'Mixed clipboard text and image are both retained');
  richEditor.dispatchEvent(new KeyboardEvent('keydown', { key: 'Delete', bubbles: true, cancelable: true }));
  assert(roots().length === 6, 'Ordinary Delete does not remove a branch');
  const siblingCount = roots().length;
  richEditor.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', shiftKey: true, bubbles: true, cancelable: true }));
  assert(roots().length === siblingCount, 'Shift+Enter stays within the current topic');
  const embedded = canvas.toDataURL();
  await paste(richEditor, '', [], '<img src="' + embedded + '"><img src="data:image/svg+xml;base64,PHN2Zz4="><img src="https://example.invalid/image.png">');
  assert(richBox.querySelectorAll('img').length === 2, 'Accept embedded raster images, ignore SVG and remote image sources');
  richBox.querySelectorAll('.mind-image-remove')[1].click();
  roots()[0].querySelector('.mind-add').click();
  const hostile = '</script><script>globalThis.mindInjected = true</script>';
  edit(document.activeElement, hostile);
  await paste(document.activeElement, '', [image]);
  assert(document.activeElement.parentElement.querySelector('img'), 'Child topics also accept images');
  const collapse = roots()[0].querySelector('.mind-toggle');
  collapse.click();
  assert(roots()[0].querySelector('ul').hidden && roots()[0].querySelector('.mind-toggle').getAttribute('aria-expanded') === 'false', 'Collapse descendants');
  roots()[0].querySelector('.mind-toggle').click();
  assert(!roots()[0].querySelector('ul').hidden, 'Expand descendants');
  roots()[0].querySelector('.mind-toggle').click();
  nav('总览');
  assert([...document.querySelectorAll('.chapter .name')].some(item => item.textContent === '团队计划'), 'Overview reflects renamed module');
  nav('团队计划');
  assert(roots().length === 6 && roots()[0].querySelector(':scope > ul .mind-topic').innerText === hostile, 'Preserve changes between chapters');
  const createURL = URL.createObjectURL;
  const anchorClick = HTMLAnchorElement.prototype.click;
  let saved;
  URL.createObjectURL = blob => { saved = blob; return createURL(blob); };
  HTMLAnchorElement.prototype.click = () => {};
  try { document.querySelector('.mind-save').click(); }
  finally { URL.createObjectURL = createURL; HTMLAnchorElement.prototype.click = anchorClick; }
  assert(saved instanceof Blob, 'Offline Save downloads HTML');
  const html = await saved.text();
  const payload = JSON.parse(/id="report-data">(.*?)<\/script>/s.exec(html)[1]);
  const tree = JSON.parse(payload.report.mindMap);
  const topics = tree.children;
  assert(tree.text === '团队计划' && payload.report.sections[0].title === '团队计划', 'Export module name');
  assert(topics[0].collapsed && roots()[0].querySelector('ul').hidden, 'Export collapsed state');
  assert(topics.length === 6 && topics.at(-1).text === '', 'Save empty nodes and more than five topics');
  assert(topics[0].children[0].text === hostile && !globalThis.mindInjected, 'Save user text without executing HTML');
  assert(topics[1].text.includes(richText) && topics[1].images.length === 1 && topics[0].children[0].images.length === 1, 'Export multiline text and images at multiple levels');
  assert(payload.report.mindMap.length > 20000, 'Images pass the former 20 KB save ceiling');
  assert(!html.includes(hostile), 'Encode script tags in exported data');
  assert(new DOMParser().parseFromString(html, 'text/html').querySelectorAll('script').length === 2, 'Export preserves data and runtime scripts');
  while (roots().length) press(input(roots()[0]), 'Delete');
  assert(document.activeElement.getAttribute('aria-label') === '模块名称', 'Deleting all branches focuses the central topic');
  rootAdd().click();
  assert(roots().length === 1 && document.activeElement.matches('.mind-topic'), 'Recover from an empty map');
  return { html, message: 'Mind map editing and offline save checks passed' };
})()
'@
    $encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($check))
    $result = & agent-browser --session crm-mind-map-test eval -b $encoded --json | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0) { throw "Mind map interaction checks failed: $($result | ConvertTo-Json -Depth 5 -Compress)" }
    Write-Output $result.data.result.message
    $html = $result.data.result.html
    [IO.File]::WriteAllText($preview, $html)
    & agent-browser --session crm-mind-map-test open ([Uri]$preview).AbsoluteUri
    $check = @'
document.querySelectorAll('nav button')[1].click();
const topics = document.querySelector('.mind-root > ul').children;
if (topics.length !== 6 || topics[5].querySelector('.mind-topic').innerText !== '' || !topics[0].querySelector('ul .mind-topic') || !topics[0].querySelector('ul').hidden || document.querySelector('nav button:nth-child(2)').textContent !== '团队计划') throw new Error('Saved nodes, module name and collapse state must survive reopening');
if (topics[1].querySelectorAll('img').length !== 1 || topics[0].querySelectorAll('img').length !== 1 || !topics[1].querySelector('.mind-topic').innerText.includes('\n第二段内容')) throw new Error('Images and multiline text must survive reopening');
'Saved JSON nodes reopened successfully'
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($check)))
    if ($LASTEXITCODE -ne 0) { throw 'Saved map reload failed' }
    $setup = @'
{
const editor = document.querySelector('.mind-root > ul > li:nth-child(2) .mind-topic');
const image = editor.querySelector('.mind-image').cloneNode(true);
editor.replaceChildren(document.createTextNode('甲'), image, document.createTextNode('乙'));
editor.dispatchEvent(new Event('input', { bubbles: true }));
editor.focus();
const range = document.createRange(); range.setStartBefore(image); range.collapse(true);
getSelection().removeAllRanges(); getSelection().addRange(range);
'Placed text caret before the image'
}
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($setup)))
    & agent-browser --session crm-mind-map-test press ArrowRight
    & agent-browser --session crm-mind-map-test press Backspace
    $deleted = @'
{
const editor = document.querySelector('.mind-root > ul > li:nth-child(2) .mind-topic');
if (editor.querySelector('img') || editor.textContent !== '甲乙' || document.querySelector('.mind-root > ul').children.length !== 6) throw new Error('Native deletion must remove only the image and preserve adjacent text and branches');
'Native image deletion preserved text and branches'
}
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($deleted)))
    if ($LASTEXITCODE -ne 0) { throw 'ArrowRight + Backspace regression' }
    & agent-browser --session crm-mind-map-test press Control+z
    $restored = @'
{
const editor = document.querySelector('.mind-root > ul > li:nth-child(2) .mind-topic');
if (editor.querySelectorAll('img').length !== 1 || editor.textContent !== '甲乙') throw new Error('Undo must restore the image between the original text');
'Undo restored the image'
}
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($restored)))
    if ($LASTEXITCODE -ne 0) { throw 'Undo regression' }
    & agent-browser --session crm-mind-map-test click '.mind-root > ul > li:nth-child(2) > .mind-node img'
    & agent-browser --session crm-mind-map-test press Delete
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($deleted)))
    if ($LASTEXITCODE -ne 0) { throw 'Click + Delete regression' }
    & agent-browser --session crm-mind-map-test press Control+z
    $after = @'
{
const editor = document.querySelector('.mind-root > ul > li:nth-child(2) .mind-topic');
editor.focus(); const range = document.createRange(); range.setStartAfter(editor.querySelector('.mind-image')); range.collapse(true);
getSelection().removeAllRanges(); getSelection().addRange(range);
'Placed text caret after the image'
}
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($after)))
    & agent-browser --session crm-mind-map-test press ArrowLeft
    & agent-browser --session crm-mind-map-test press Delete
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($deleted)))
    if ($LASTEXITCODE -ne 0) { throw 'ArrowLeft + Delete regression' }
    & agent-browser --session crm-mind-map-test press Control+z
    $save = @'
(async () => {
  const createURL = URL.createObjectURL, click = HTMLAnchorElement.prototype.click;
  let saved;
  URL.createObjectURL = blob => { saved = blob; return createURL(blob); };
  HTMLAnchorElement.prototype.click = () => {};
  try { document.querySelector('.mind-save').click(); }
  finally { URL.createObjectURL = createURL; HTMLAnchorElement.prototype.click = click; }
  const html = await saved.text();
  const tree = JSON.parse(JSON.parse(/id="report-data">(.*?)<\/script>/s.exec(html)[1]).report.mindMap);
  if (JSON.stringify(tree.children[1].content) !== JSON.stringify(['甲', 0, '乙'])) throw new Error('Persist the exact text/image/text order');
  return html;
})()
'@
    $native = & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($save))) --json | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0) { throw "Native edit save failed: $($native.error)" }
    [IO.File]::WriteAllText($preview, $native.data.result)
    & agent-browser --session crm-mind-map-test open ([Uri]$preview).AbsoluteUri
    $reopen = @'
{
document.querySelectorAll('nav button')[1].click();
const editor = document.querySelector('.mind-root > ul > li:nth-child(2) .mind-topic');
if (editor.childNodes[0].textContent !== '甲' || !editor.childNodes[1].matches('.mind-image') || editor.childNodes[2].textContent !== '乙') throw new Error('Reopen inline image between the original text');
'Native image edit and ordered-content reload checks passed'
}
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($reopen)))
    if ($LASTEXITCODE -ne 0) { throw 'Inline image reload regression' }
    $payload = [regex]::Match($html, 'id="report-data">(.*?)</script>', 'Singleline').Groups[1].Value | ConvertFrom-Json
    $payload.report.mindMap = (($payload.report.mindMap | ConvertFrom-Json).children | ConvertTo-Json -Depth 100 -Compress)
    $json = ($payload | ConvertTo-Json -Depth 100 -Compress).Replace('<', '\u003c')
    $arrayHtml = [regex]::Replace($html, '(?<=id="report-data">).*?(?=</script>)', [Text.RegularExpressions.MatchEvaluator]{ param($match) $json }, 'Singleline')
    [IO.File]::WriteAllText($preview, $arrayHtml)
    & agent-browser --session crm-mind-map-test open ([Uri]$preview).AbsoluteUri
    $check = @'
document.querySelectorAll('nav button')[1].click();
if (document.querySelector('.mind-root > ul').children.length !== 6) throw new Error('Preserve topics saved by the previous array format');
'Previous array format reopened successfully'
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($check)))
    if ($LASTEXITCODE -ne 0) { throw 'Previous format compatibility failed' }
    $payload.report.mindMap = "旧主题`n  已有子主题`n    三级主题`n另一个主题"
    $json = ($payload | ConvertTo-Json -Depth 100 -Compress).Replace('<', '\u003c')
    $legacyHtml = [regex]::Replace($html, '(?<=id="report-data">).*?(?=</script>)', [Text.RegularExpressions.MatchEvaluator]{ param($match) $json }, 'Singleline')
    [IO.File]::WriteAllText($preview, $legacyHtml)
    & agent-browser --session crm-mind-map-test open ([Uri]$preview).AbsoluteUri
    $check = @'
document.querySelectorAll('nav button')[1].click();
const topics = document.querySelector('.mind-root > ul').children;
if (topics.length !== 2 || topics[0].querySelector('.mind-topic').innerText !== '旧主题' || topics[0].querySelectorAll('.mind-topic').length !== 3) throw new Error('Preserve legacy outline topics and nesting');
'Legacy outline reopened successfully'
'@
    & agent-browser --session crm-mind-map-test eval -b ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($check)))
    if ($LASTEXITCODE -ne 0) { throw 'Legacy map compatibility failed' }
} finally {
    & agent-browser --session crm-mind-map-test close
    Pop-Location
}
