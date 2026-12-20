// Trusted self-authored examples only. Never reads or evaluates community source programs.
const cases = [
 {code:"result.trim().split('|').map(x => x.trim()).filter(x => x.length > 0).join('\\n')",input:' 甲 | |乙 ',run:r=>r.trim().split('|').map(x=>x.trim()).filter(x=>x.length>0).join('\n')},
 {code:"result.replace(/(甲)(乙)/g,'$2$1')",input:'甲乙甲乙',run:r=>r.replace(/(甲)(乙)/g,'$2$1')},
 {code:"result.replace('甲','$$$&')",input:'甲乙',run:r=>r.replace('甲','$$$&')},
 {code:"JSON.stringify(result.split('|'))",input:'甲||',run:r=>JSON.stringify(r.split('|'))},
 {code:"result.substring(4,1)",input:'abcd',run:r=>r.substring(4,1)},
 {code:"result.slice(-3,-1)",input:'abcd',run:r=>r.slice(-3,-1)},
 {code:"result.slice(1,2)",input:'😀',run:r=>r.slice(1,2)},
 {code:"encodeURIComponent(result)",input:'中文 + 测试',run:r=>encodeURIComponent(r)},
 {code:"decodeURIComponent(result)",input:'%2B+%20%E4%B8%AD',run:r=>decodeURIComponent(r)},
 {code:"JSON.stringify(result.match(/(\\d+)-(\\d+)/))",input:'12-34',run:r=>JSON.stringify(r.match(/(\d+)-(\d+)/))},
 {code:"JSON.stringify(result.match(/\\d+/g))",input:'12-34',run:r=>JSON.stringify(r.match(/\d+/g))},
 {code:"var a=result.split(','); var b=a.reverse(); a.join(',')+'|'+b.join(',')",input:'a,b',run:r=>{const a=r.split(',');const b=a.reverse();return a.join(',')+'|'+b.join(',')}},
 {code:"JSON.stringify(JSON.parse(result).data.map((x,i) => ({title:x.title,url:'/chapter/'+(i+1)})))",input:'{"data":[{"title":"第一章"},{"title":"第二章"}]}',run:r=>JSON.stringify(JSON.parse(r).data.map((x,i)=>({title:x.title,url:'/chapter/'+(i+1)})))},
 {code:"JSON.parse(result).data[0].n == 1 ? 'yes' : 'no'",input:'{"data":[{"n":1}]}',run:r=>JSON.parse(r).data[0].n==1?'yes':'no'},
 {code:"JSON.stringify(result.split(null))",input:'anullbnull',run:r=>JSON.stringify(r.split(null))},
 {code:"result.split(',').join(null)",input:'a,b',run:r=>r.split(',').join(null)},
 {code:"result.substring(1,null)",input:'abcd',run:r=>r.substring(1,null)},
 {code:"result.slice(1,null)",input:'abcd',run:r=>r.slice(1,null)},
 {code:"result.trim()",input:'\u00a0hello\ufeff',run:r=>r.trim()},
 {code:"JSON.stringify(result)",input:'</script>\"\\\n\u2028😀',run:r=>JSON.stringify(r)},
 {code:"JSON.stringify(JSON.parse(result))",input:'{\"id\":1234567890123,\"n\":0.000001}',run:r=>JSON.stringify(JSON.parse(r))}
];
console.log(JSON.stringify(cases.map(({code,input,run})=>({code,input,expected:run(input)})),null,2));
