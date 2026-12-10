const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('fs'),path=require('path'),ts=require('typescript'),React=require('react');
const {renderToStaticMarkup}=require('react-dom/server');
const {MemoryRouter}=require('react-router-dom');
const {QueryClient,QueryClientProvider}=require('@tanstack/react-query');
function load(file){const out={};new Function('exports','require',ts.transpileModule(fs.readFileSync(file,'utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS,jsx:ts.JsxEmit.ReactJSX,target:ts.ScriptTarget.ES2020}}).outputText)(out,name=>{if(name.endsWith('.css')||name.includes('/clients/'))return {};if(name.includes('authStore'))return {useAuthStore:fn=>fn({user:{id:1}})};if(name.startsWith('.'))return load(path.resolve(path.dirname(file),name+'.ts'));return require(name);});return out;}
const {LearningProgressPage}=load(path.resolve(__dirname,'../pages/progress/LearningProgressPage.tsx'));
function render(level,done=true){const c=new QueryClient({defaultOptions:{queries:{staleTime:Infinity,retry:false}}});c.setQueryData(['progress-courses',1],[{id:3,code:'CUSTOM',name:'Custom',jlptLevel:level}]);c.setQueryData(['learning-progress',1,3],{name:'Custom',chapters:[{id:4,chapterNo:1,title:'One',lessons:[{id:1,skillType:'GRAMMAR',completed:done},{id:2,skillType:'VOCABULARY',completed:false}]}]});c.setQueryData(['progress-streak',1],{currentStreak:0,longestStreak:0});const html=renderToStaticMarkup(React.createElement(QueryClientProvider,{client:c},React.createElement(MemoryRouter,null,React.createElement(LearningProgressPage))));c.clear();return html;}
test('configured target highlights only its own JLPT marker; ring measures course completion',()=>{for(const level of ['N5','N4','N3','N2','N1']){const html=render(level);assert.equal((html.match(/class="is-target"/g)||[]).length,1);assert.ok(html.includes(`class="is-target"><span>${level}</span>`));assert.ok(html.includes('aria-valuenow="50"'));}});
test('unassigned target highlights no level and zero progress stays zero',()=>{const html=render(null,false);assert.ok(!html.includes('class="is-target"'));assert.ok(html.includes('aria-valuenow="0"'));});
