// node scripts/check-weekly-submit.cjs — execute the real submit handlers without a browser/build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const handlers = [
  ['Contract/List.tsx', 'handleSubmitWeek', 'contract'],
  ['Invoice/List.tsx', 'handleSubmitWeek', 'invoice'],
  ['Payment/List.tsx', 'handleSubmitWeek', 'payment'],
  ['Issue/List.tsx', 'handleSubmitWeek', 'issue'],
  ['Patch/List.tsx', 'handleSubmitWeek', 'patch'],
  ['CustomerCare/ServiceDone.tsx', 'handleSubmitWeek', 'customer_service'],
  ['ProjectHandover/List.tsx', 'handleSubmitWeek', 'handover'],
  ['Mojiadi/List.tsx', 'handleSubmitWeek', 'mojiadi'],
  ['BusinessLead/List.tsx', 'submit', 'business_lead'],
  ['BusinessPromotion/BidInfo.tsx', 'submit', 'bid_info'],
  ['TaskSummary/ProjectForecastTracking.tsx', 'handleSubmitWeek', 'project_forecast'],
  ['BusinessPromotion/List.tsx', 'submit', 'business_promotion'],
  ['BusinessPromotion/MarketResearch.tsx', 'submit', 'market_research'],
  ['ShortGoal/index.tsx', 'submit', 'short_goal'],
];

function setup([file, name, moduleType], result = { submitted: true }, options = {}) {
  const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages', file), 'utf8');
  const ast = ts.createSourceFile(file, source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let declaration;
  const visit = node => {
    if (ts.isVariableDeclaration(node) && node.name.getText(ast) === name) declaration = node;
    ts.forEachChild(node, visit);
  };
  visit(ast);
  assert(declaration, file);
  const compiled = ts.transpileModule(`const ${declaration.getText(ast)};`, { compilerOptions: {
    module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.ReactJSX,
  } }).outputText;
  const state = { calls: [], dialogs: [], messages: [], marked: 0, refreshed: 0, busy: [],
    board: { editable: true, week: { start: '2026-11-30' }, revision: 7, current: [{}], next: [], submitted: false },
    dirty: false, ...options };
  const scope = {
    alive: { current: true }, board: state.board, dirty: state.dirty,
    submitWeek: async (...args) => {
      state.calls.push(args);
      assert.equal(args[0], moduleType);
      if (state.error) throw state.error;
      return { data: result };
    },
    markSubmitted: () => state.marked++, refreshSubmitStatus: () => state.refreshed++,
    setSubmitting: value => state.busy.push(value),
    showValidationFailure: (url, content) => state.messages.push({ type: 'warning', content }),
    setBoard: update => { state.board = update(state.board); },
    modal: Object.fromEntries(['confirm', 'warning'].map(type => [type, props => state.dialogs.push({ type, ...props })])),
    message: Object.fromEntries(['success', 'warning', 'error'].map(type => [type, content => state.messages.push({ type, content })])),
  };
  const run = new Function('scope', 'state', 'require', 'exports', `
    const { alive, board, dirty, submitWeek, markSubmitted, refreshSubmitStatus, setSubmitting, setBoard, modal, message, showValidationFailure } = scope;
    ${compiled}
    return ${name};
  `)(scope, state, req, {});
  return { state, run };
}

(async () => {
  for (const handler of handlers) {
    for (const result of [{ submitted: true }, { submitted: false }, null]) {
      const { state, run } = setup(handler, result, result === null ? { error: new Error('数据校验失败') } : {});
      await run();
      assert.equal(state.calls.length, 1, handler[0]);
      assert.equal(state.dialogs.length, 0, 'Normal submission must not open a confirmation dialog');
      assert.equal(state.messages.length, 0, 'Submission must rely on green status or existing interceptor errors');
      assert.equal(state.marked + Number(state.board.submitted), Number(!!result?.submitted), 'Only confirmed success may turn green');
      if (handler[2] === 'short_goal') {
        assert.deepEqual(state.calls[0], ['short_goal', undefined, { weekStart: '2026-11-30', revision: 7 }]);
        assert.deepEqual(state.busy, [true, false], 'Always release the submitting state');
      }
    }
  }

  const promotion = handlers.find(h => h[2] === 'business_promotion');
  const pending = setup(promotion, { submitted: false, needsConfirmation: true });
  await pending.run();
  assert.equal(pending.state.marked, 0, 'A reminder must not turn the button green');

  const shortGoal = handlers.find(h => h[2] === 'short_goal');
  for (const options of [{ dirty: true }, { board: { editable: false } }, { board: { editable: true, current: [], next: [] } }]) {
    const { state, run } = setup(shortGoal, undefined, options);
    await run();
    assert.equal(state.calls.length, 0, 'Keep saved-goal prerequisites');
    assert.equal(state.messages[0].type, 'warning');
  }
  console.log(`PASS: all ${handlers.length} submit handlers, success/failure, promotion confirmation, and saved-goal guards`);
})().catch(error => { console.error(error); process.exitCode = 1; });
