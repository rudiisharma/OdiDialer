export function parseCSV(input) {
 const s=input.replace(/^\uFEFF/,''); let rows=[], row=[], field='', quoted=false, closed=false;
 const push=()=>{row.push(field);field='';closed=false};
 const line=()=>{push();if(row.some(v=>v.trim()))rows.push(row);row=[]};
 for(let i=0;i<s.length;i++){let c=s[i];if(quoted){if(c==='"'){if(s[i+1]==='"'){field+='"';i++}else{quoted=false;closed=true}}else field+=c;continue}
 if(c===','){push()}else if(c==='\r'||c==='\n'){if(c==='\r'&&s[i+1]==='\n')i++;line()}else if(c==='"'&&field===''&&!closed){quoted=true}else if(c==='"'||closed){throw Error('Malformed CSV quoting')}else field+=c;}
 if(quoted)throw Error('Unclosed quoted field');if(field||row.length||closed)line();
 if(!rows.length)throw Error('Empty CSV');const header=rows.shift().map(x=>x.trim().toLowerCase().replace(/[ _-]+/g,' '));
 const a=header.findIndex(x=>['business name','business','name'].includes(x)),b=header.findIndex(x=>['mobile number','phone number','mobile','phone'].includes(x));
 if(a<0||b<0)throw Error('Required headers: Business Name, Mobile Number');
 if(rows.some(r=>r.length!==header.length))throw Error('Each row must have the same number of fields as the header');
 if(rows.length>10000||!rows.length)throw Error('Use 1–10,000 rows per file');
 return rows.map(r=>({business_name:r[a].trim(),phone:r[b].trim()}));
}
export function csvCell(x){let s=String(x??'');if(/^[\s]*[=+@-]/.test(s)||/^[\t\r\n]/.test(s))s="'"+s;return '"'+s.replaceAll('"','""')+'"'}
