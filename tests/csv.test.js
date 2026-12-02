import {test} from 'node:test';import assert from 'node:assert/strict';import {parseCSV,csvCell} from '../web/csv.js';
test('quoted business and phone',()=>assert.deepEqual(parseCSV('\uFEFFBusiness Name,Mobile Number\r\n"A, B",+919876543210\r\n'),[{business_name:'A, B',phone:'+919876543210'}]));
test('escaped quotes and newlines',()=>assert.equal(parseCSV('name,phone\n"A ""B""\nC",1234567890')[0].business_name,'A "B"\nC'));
test('reject bad fields and headers',()=>{assert.throws(()=>parseCSV('a,b\n1,2'));assert.throws(()=>parseCSV('name,phone\n"x,1'));assert.throws(()=>parseCSV('name,phone\na,1,2'));});
test('spreadsheet formula escaping',()=>assert.equal(csvCell('=1+1'),'"\'=1+1"'));
