/** 为每一页单独截图（1920x1080），保存到 华为杯/截图素材 */
import fs from 'node:fs'

const PORT = 9222
const OUT = 'C:/Users/swhc6/Desktop/华为杯/截图素材'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
fs.mkdirSync(OUT, { recursive: true })

const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
const page = list.find((t) => t.type === 'page' && t.url.includes('127.0.0.1:4173'))
if (!page) throw new Error('no page')
const ws = new WebSocket(page.webSocketDebuggerUrl)
let id = 0
const pending = new Map()
const send = (method, params = {}) => new Promise((res, rej) => {
  const i = ++id
  pending.set(i, { res, rej })
  ws.send(JSON.stringify({ id: i, method, params }))
})
ws.onmessage = (ev) => {
  const m = JSON.parse(ev.data)
  if (m.id && pending.has(m.id)) {
    const { res, rej } = pending.get(m.id)
    pending.delete(m.id)
    m.error ? rej(new Error(JSON.stringify(m.error))) : res(m.result)
  }
}
await new Promise((r) => (ws.onopen = r))
await send('Page.enable')
await send('Runtime.enable')
await send('Emulation.setDeviceMetricsOverride', { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false })
await send('Page.navigate', { url: 'http://127.0.0.1:4173/?project=37' })
await sleep(4500)

const evalJs = (expr) => send('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true })
const clickText = (text, exact = false) => evalJs(`(()=>{
  const b=[...document.querySelectorAll('button')].find(x=> ${exact ? 'x.textContent.trim()===' : 'x.textContent.trim().includes('}${JSON.stringify(text)}${exact ? '' : ')'});
  if(!b) throw new Error('button not found: '+${JSON.stringify(text)});
  b.click(); return true;
})()`)
const shot = async (name) => {
  const r = await send('Page.captureScreenshot', { format: 'png' })
  fs.writeFileSync(`${OUT}/${name}`, Buffer.from(r.data, 'base64'))
  console.log('saved', name)
}

await evalJs(`(()=>{window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));return true})()`)
await sleep(400)

await clickText('适应', true)
await sleep(1300)
await shot('05-装配拓扑.png')

await clickText('校验可运行性')
await sleep(1900)
await shot('06-校验问题清单.png')

await clickText('推演分析')
await sleep(1900)
await shot('07-传播推演.png')

await evalJs(`(()=>{const g=[...document.querySelectorAll('g[data-node-id]')].find(x=>x.textContent.includes('MySQL-主'));if(!g)return false;const r=g.getBoundingClientRect();g.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,clientX:r.x+r.width/2,clientY:r.y+r.height/2}));return true})()`)
await clickText('+', true)
await clickText('+', true)
await sleep(1300)
await shot('08-故障路径放大.png')

await clickText('恢复方案')
await sleep(1900)
await shot('09-恢复方案对比.png')

await clickText('增强')
await sleep(1900)
await shot('10-级联风险.png')

await clickText('AI 诊断')
await sleep(3200)
await shot('11-AI诊断.png')

await clickText('历史')
await sleep(1800)
await shot('12-历史回看.png')

console.log('done')
ws.close()
