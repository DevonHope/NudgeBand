const {chromium}=require('playwright');const fs=require('fs');
(async()=>{const [,,data,sel,out,scale,cycle]=process.argv;
const b=await chromium.launch();const p=await b.newPage({viewport:{width:412,height:900},deviceScaleFactor:+scale});
const html=fs.readFileSync(__dirname+'/mock.html','utf8').replace('<script>',`<script>window.NIGHTS=${fs.readFileSync(data)};window.TZ_OFFSET_H=-5;window.SEL=${sel};window.CYCLE=${cycle||'null'};</script><script>`);
await p.setContent(html);await p.locator('#app').screenshot({path:out});await b.close()})();
