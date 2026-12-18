const {chromium} = require('playwright')
const {pathToFileURL} = require('node:url')
const path = require('node:path')
process.chdir(__dirname)
async function run(){
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM || undefined})
 try{
  for(const t of ['arcade','studio','hours','emulator']){
   for(const p of ['home','player','lyrics','shop','flow','board']){
    const file=t+'-'+p
    if(t==='emulator' && (p!=='board'||!require('node:fs').existsSync('emulator/flow.png')))continue
    if(process.argv[2] && !file.match(process.argv[2])) continue
    const viewport=p==='board'?{width:1400,height:1300}:p==='flow'?{width:2856,height:1280}:{width:1280,height:2856}
    const page=await browser.newPage({viewport})
    page.on('pageerror',console.error)
    await page.goto(pathToFileURL(path.resolve('render.html')).href+'?'+file)
    if(p!=='board')await page.addStyleTag({content:'body{zoom:3}'})
    await page.evaluate(async()=>{ await Promise.all([...document.images].map(img=>img.decode()));await document.fonts.ready })
    const el=page.locator(p==='board'?'.board':'.frame')
    const bounds=await el.boundingBox()
    if(!bounds)throw new Error('Empty frame '+file)
    if(p==='board') await el.screenshot({path:file+'.jpg',quality:94})
    else await page.screenshot({path:'screens/'+file+'.png'})
    console.log(file)
    await page.close()
   }
  }
 }finally{await browser.close()}
}
run().catch(err=>{console.error(err);process.exitCode=1})
