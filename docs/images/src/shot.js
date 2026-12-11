const {chromium}=require('playwright');
(async()=>{const b=await chromium.launch({args:['--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});const p=await b.newPage({viewport:{width:1600,height:1000}});
p.on('console',m=>console.log(m.text()));p.on('pageerror',e=>console.log('ERR',e.message));
for(const [name,qs] of [['band','s=band'],['dock','s=dock&lift=6'],['dock-seated','s=dock'],['dockempty','s=dockempty']]){
 await p.goto('http://127.0.0.1:8765/index.html?'+qs); await p.waitForFunction('window.done',null,{timeout:60000});
 await p.locator('canvas').screenshot({path:'out/'+name+'.png'});}
await b.close();})();
