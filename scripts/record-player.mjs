// Small, self-contained low-poly Christmas gramophone for the spatial music player.
export function recordPlayerGeometry() {
  const model={asset:{version:"2.0",generator:"Fuzzy low-poly gramophone"},scene:0,scenes:[{nodes:[]}],nodes:[],meshes:[],materials:[],buffers:[],bufferViews:[],accessors:[]};
  const parts=[];let bytes=0;
  const material=(name,color,emissive=false)=>model.materials.push({name,pbrMetallicRoughness:{baseColorFactor:color,metallicFactor:emissive?.15:0,roughnessFactor:.72},doubleSided:true,...(emissive?{emissiveFactor:color.slice(0,3).map(v=>v*.32)}:{})})-1;
  const pine=material("Cedar wood",[.34,.16,.08,1]), cream=material("Carved ivory",[.93,.82,.62,1]), gold=material("Warm brass",[.75,.48,.12,1],true), vinyl=material("Vinyl",[.018,.02,.027,1]), label=material("Cranberry label",[.40,.055,.07,1]);
  function acc(values,type="VEC3"){const a=new Float32Array(values),dims=type==="VEC3"?3:1,view=model.bufferViews.push({buffer:0,byteOffset:bytes,byteLength:a.byteLength})-1;bytes+=a.byteLength;parts.push(a);return model.accessors.push({bufferView:view,componentType:5126,count:a.length/dims,type})-1;}
  function mesh(name,vertices,mat){const p=acc(vertices),id=model.meshes.push({name,primitives:[{attributes:{POSITION:p},material:mat,mode:4}]})-1;return id;}
  function add(name,vertices,mat,x=0,y=0,z=0){model.scenes[0].nodes.push(model.nodes.push({name,mesh:mesh(name,vertices,mat),translation:[x,y,z]})-1);}
  function box(w,h,d){const x=w/2,y=h/2,z=d/2,p=[[-x,-y,-z],[x,-y,-z],[x,y,-z],[-x,y,-z],[-x,-y,z],[x,-y,z],[x,y,z],[-x,y,z]],faces=[[0,1,2,3],[4,7,6,5],[0,4,5,1],[3,2,6,7],[1,5,6,2],[0,3,7,4]],out=[];for(const f of faces)out.push(...f.flatMap(i=>p[i]),...([f[0],f[2],f[3]].flatMap(i=>p[i])));return out;}
  function disc(r,h,n=12){const out=[];for(let i=0;i<n;i++){const a=i*Math.PI*2/n,b=(i+1)*Math.PI*2/n,p0=[r*Math.cos(a),-h/2,r*Math.sin(a)],p1=[r*Math.cos(b),-h/2,r*Math.sin(b)],q0=[r*Math.cos(a),h/2,r*Math.sin(a)],q1=[r*Math.cos(b),h/2,r*Math.sin(b)];out.push(...p0,...p1,...q1,...p0,...q1,...q0,...[0,h/2,0],...q0,...q1,...[0,-h/2,0],...p1,...p0);}return out;}
  // Cabinet, feet and elevated turntable.
  add("Gramophone cabinet",box(.74,.38,.56),cream,0,.22,0);
  for(const x of[-.29,.29])for(const z of[-.21,.21])add("Carved foot",disc(.065,.12,8),pine,x,.06,z);
  add("Turntable plinth",box(.68,.075,.51),pine,0,.46,0);
  add("Spinning record",disc(.255,.020,18),vinyl,0,.515,0);
  add("Record label",disc(.073,.023,12),label,0,.532,0);
  add("Record spindle",disc(.016,.065,8),gold,0,.57,0);
  // Decorative upright, horn and tone arm.
  add("Gramophone upright",box(.07,.63,.07),pine,.28,.72,.10);
  add("Tone arm",box(.38,.035,.035),gold,.10,.75,.06);
  add("Needle head",box(.07,.055,.06),gold,-.10,.735,.06);
  const horn=disc(.32,.10,12);add("Gramophone flower horn",horn,gold,.25,1.05,.10);
  const hornNode=model.nodes.at(-1);hornNode.scale=[1,.72,1];hornNode.rotation=[0,0,Math.sin(-Math.PI/4),Math.cos(-Math.PI/4)];
  const bin=Buffer.concat(parts.map(a=>Buffer.from(a.buffer)));
  model.buffers=[{byteLength:bin.length}];
  const json=Buffer.from(JSON.stringify(model)),pad=(4-json.length%4)%4,binPad=(4-bin.length%4)%4,total=12+8+json.length+pad+8+bin.length+binPad,output=Buffer.alloc(total);output.writeUInt32LE(0x46546c67,0);output.writeUInt32LE(2,4);output.writeUInt32LE(total,8);output.writeUInt32LE(json.length+pad,12);output.writeUInt32LE(0x4e4f534a,16);json.copy(output,20);output.fill(0x20,20+json.length,20+json.length+pad);const at=20+json.length+pad;output.writeUInt32LE(bin.length+binPad,at);output.writeUInt32LE(0x004e4942,at+4);bin.copy(output,at+8);return output;
}
