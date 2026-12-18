// Static, deterministic design frames. No network or app service needed.
const styles = ['arcade','studio','hours']
const names = ['Midnight Arcade','Obsidian Studio','After Hours']
const pages = ['home','player','lyrics','shop','flow']
const labels = ['Home','Now Playing','Live Lyrics','Record Shop','Cover Flow']
const records = {
  drift:['Light Leaks','Mira Vale'], sun:['High Noon','Lio Park'],
  blue:['Tidal','North Index'],green:['Komorebi','Aki Ito'], red:['Off Beat','Ellis Lane']
}
const icon = (id, size=22, fill=false) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="${fill?'currentColor':'none'}" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[id]}</svg>`
const cover = (key='drift',cl='') => `<img draggable="false" class="art ${cl}" src="art/${key}.png" alt="${records[key]?.[0]||''}">`
const side = dir => `<svg width="35" height="32" viewBox="0 0 32 32" style="transform:scaleX(${dir})" fill="currentColor"><path d="M3 7Q3 4 6 6L16 13V7Q16 4 19 6L30 14Q32 16 30 18L19 26Q16 28 16 25V19L6 26Q3 28 3 25Z"/></svg>`
const pause = (s=32) => `<svg width="${s}" height="${s}" viewBox="0 0 32 32" fill="currentColor"><rect x="6" y="4" width="7.5" height="24" rx="2.4"/><rect x="18.5" y="4" width="7.5" height="24" rx="2.4"/></svg>`
const status = `<div class="status"><span>9:41</span>${icon('Wifi',16)}<svg width="15" height="15"><path fill="currentColor" d="M0 14L14 0V14Z"/></svg>${icon('BatteryFull',21)}</div>`
const group = (a,b) => `<div class="titles"><b>${a}</b><span>${b}</span></div>`
const listening = group('Slow Motion','Mira Vale')
const dots = icon('Ellipsis',25)
const albumList = (keys,cl='') => `<div class="albums ${cl}">${keys.map(k=>`<div>${cover(k)}${group(...records[k])}</div>`).join('')}</div>`
const heading = name => `<h3>${name}${icon('ChevronRight',20)}</h3>`
const dock = shop => `<div class="dock">
  <div class="mini glass">${cover()}${listening}${pause(23)}${side(1)}<div class="played"></div></div>
  <div class="nav glass">${['House','LibraryBig','Store','Search'].map((key,i)=>`<div class="${i===(shop?2:0)?'active':''}">${icon(key,24)}${['Home','Library','Shop','Search'][i]}</div>`).join('')}</div>
  </div>`
const home = t => `
  <div class="homehead"><h1>Home</h1><div class="round glass">${icon('History')}</div><div class="round glass">${icon('Settings')}</div></div>
  ${t==='arcade'?`<div class="railWrap">${heading('Continue listening')}${albumList(['drift','sun','blue'],'large')}</div>
  ${heading('Recently added')}${albumList(['green','red','blue'])}
  ${heading('On repeat')}${albumList(['sun','blue','drift'])}`:
  t==='studio'?`<div class="featured"><div class="disc"></div>${cover()}<div class="featureInfo"><span class="brow">${icon('AudioLines',16)} Continue listening</span>${group('Light Leaks','Mira Vale')}<i class="round">${pause(19)}</i></div></div>
  ${heading('Recently added')}${albumList(['green','red','blue'])}${heading('On repeat')}${albumList(['sun','drift','blue'])}`:
  `<div class="heroArt">${cover()}<section><div class="brow">Continue listening</div><h2>Light Leaks</h2>Mira Vale<i class="round glass">${pause(23)}</i></section></div>
  ${heading('Recently added')}${albumList(['green','red','blue'])}${heading('On repeat')}${albumList(['sun','blue','drift'])}`}
  ${dock(false)}`
const controls = `<div class="controls">${icon('Shuffle',21)}${side(-1)}<div class="play">${pause(36)}</div>${side(1)}${icon('Repeat',21)}</div>`
const seek = `<div class="seek"><div class="line"><div class="played"></div></div><div class="times">2:14<span>−3:08</span></div></div>`
const toolsRow = `<div class="tools"><i>${icon('MessageSquareQuote',24)}</i><div class="out glass">${icon('Headphones',17)} Studio DAC ${icon('ChevronRight',14)}</div><i>${icon('ListMusic',25)}</i></div>`
const quality = `<div class="quality">${icon('AudioLines',16)} FLAC · 24-bit / 96 kHz</div>`
const player = t => `
  <div class="playerhead">${icon('ChevronDown',28)}<b>Light Leaks</b>${dots}</div>
  <div class="sleeve">${cover()}</div>
  <div class="metadata"><div class="now">${listening}<i>${icon('Heart',25)}</i></div>${quality}</div>
  ${seek}${controls}${toolsRow}`
const lyrics = t => `
  <div class="lyrHead">${icon('ChevronDown',27)}${cover()}${listening}${dots}</div>
  <div class="lines">
    <p>There's a space between the signs</p>
    <p>Where the city lets us breathe</p>
    <p class="sung">We move in<br>slow <span>motion</span></p>
    <p>Like light across the water</p>
    <p>Stay until the colours run</p>
    <p>From the edges of the sky</p>
  </div>
  ${seek}${controls}${toolsRow}`
const shop = t => `
  ${cover(t,'scene')}<div class="veil"></div>
  <div class="shophead"><h1>Record Shop</h1><i class="glass round">${icon('Map')}</i></div>
  <div class="pin glass">${icon('Disc3',17)} Play here</div>
  <div class="carried glass">${cover('sun')}${group('High Noon','In hand')}${icon('X',17)}</div>
  ${dock(true)}`
const flow = t => `
  <div class="flowhead"><i class="glass round">${icon('X',18)}</i> <span>Albums ${icon('ChevronDown',15)}</span><i class="glass round">${icon('Search',18)}</i></div>
  <div class="stack">${['green','blue','drift','sun','red'].map((k,i)=>`<div class="lp n${i}">${cover(k)}${cover(k,'mirror')}</div>`).join('')}</div>
  <div class="flowbar">${icon('Heart',22)}${group('Light Leaks','Mira Vale')}${icon('ListMusic',24)}</div>
  <div class="compact">${side(-1)}${pause(24)}${side(1)}</div>`
function frame(t,p) {
  return `<article class="frame ${t} ${p}">${p==='flow'?'':status}${({home,player,lyrics,shop,flow})[p](t)}<div class="gesture"></div></article>`
}
