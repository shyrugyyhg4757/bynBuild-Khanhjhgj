package com.sham.missions

import android.content.res.AssetManager
import android.opengl.GLES30 as G
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VS = """#version 300 es
layout(location=0) in vec3 aP; layout(location=1) in vec3 aN; layout(location=2) in float aW;
uniform mat4 uM, uM2, uVP, uLight;
out vec3 vW, vN, vL, vX; out vec4 vS; out vec2 vT;
void main(){
  vT = vec2(0); vX = vec3(length(uM[0].xyz), length(uM[1].xyz), length(uM[2].xyz));
  vec4 w = uM * vec4(aP,1.0);
  vec3 n = transpose(inverse(mat3(uM))) * aN;
  if(aW>0.0){ w = mix(w, uM2 * vec4(aP,1.0), aW); n = mix(normalize(n), mat3(uM2)*aN, aW); }
  vW = w.xyz; vN = n;
  vL = aP * vec3(length(uM[0].xyz), length(uM[1].xyz), length(uM[2].xyz));
  vS = uLight * w; gl_Position = uVP * w;
}"""

private const val DEPTH_VS = """#version 300 es
layout(location=0) in vec3 aP; layout(location=2) in float aW; uniform mat4 uM, uM2, uVP;
void main(){ vec4 w = uM*vec4(aP,1.0); if(aW>0.0) w = mix(w, uM2*vec4(aP,1.0), aW); gl_Position = uVP * w; }"""

private const val SKIN_COMMON = """
layout(location=0) in vec3 aP; layout(location=1) in vec3 aN; layout(location=2) in vec2 aT;
layout(location=3) in vec4 aB; layout(location=4) in vec4 aW; layout(location=5) in float aArm;
uniform vec4 uBones[159]; uniform mat4 uVP;
vec4 blend(int row){ ivec4 i = ivec4(aB)*3+row;
  return aW.x*uBones[i.x] + aW.y*uBones[i.y] + aW.z*uBones[i.z] + aW.w*uBones[i.w]; }
"""

private const val SKIN_VS = """#version 300 es
""" + SKIN_COMMON + """
uniform mat4 uLight; out vec3 vW, vN, vL, vX; out vec4 vS; out vec2 vT;
void main(){
  vec4 r0 = blend(0), r1 = blend(1), r2 = blend(2), p = vec4(aP,1.0);
  vec4 w = vec4(dot(r0,p), dot(r1,p), dot(r2,p), 1.0);
  vW = w.xyz; vN = vec3(dot(r0.xyz,aN), dot(r1.xyz,aN), dot(r2.xyz,aN)); vL = aP; vT = aT; vX = vec3(aArm);
  vS = uLight*w; gl_Position = uVP*w;
}"""

private const val SKIN_DEPTH_VS = """#version 300 es
""" + SKIN_COMMON + """
void main(){ vec4 p = vec4(aP,1.0);
  gl_Position = uVP * vec4(dot(blend(0),p), dot(blend(1),p), dot(blend(2),p), 1.0); }"""

private const val DEPTH_FS = """#version 300 es
precision mediump float; void main(){}"""

private const val NOISE = """
float hash(vec2 p){ vec3 q = fract(vec3(p.xyx)*0.1031); q += dot(q,q.yzx+33.33); return fract((q.x+q.y)*q.z); }
float noise(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
  return mix(mix(hash(i),hash(i+vec2(1,0)),f.x), mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x), f.y); }
float fbm(vec2 p){ return 0.55*noise(p)+0.3*noise(p*2.1)+0.15*noise(p*4.3); }
"""

private const val FS = """#version 300 es
precision highp float; precision highp sampler2DShadow;
in vec3 vW, vN, vL, vX; in vec4 vS; in vec2 vT; out vec4 o;
uniform vec3 uColor, uSun, uSunCol, uSky, uEye;
uniform int uMat; uniform float uTime, uNight, uClip; uniform vec2 uRes;
uniform sampler2DShadow uShadow; uniform sampler2D uRefl;
uniform vec3 uColor2; uniform vec4 uHead; uniform vec3 uHeadDir;
uniform sampler2D uSkin, uNorm; uniform float uArms;
""" + NOISE + """
float shadow(){
  vec3 p = vS.xyz/vS.w*0.5+0.5;
  if(p.x<0.0||p.x>1.0||p.y<0.0||p.y>1.0||p.z>1.0) return 1.0;
  float s=0.0;
  for(int x=-2;x<=2;x++) for(int y=-2;y<=2;y++)
    s += texture(uShadow, vec3(p.xy+vec2(x,y)/1900.0, p.z-0.0018));
  return s/25.0;
}
void main(){
  if(vW.y < uClip) discard;
  vec3 n = normalize(vN), v = normalize(uEye-vW);
  if(dot(n,v) < (uMat==12 ? 0.0 : -0.3) && uMat != 8) n = -n;
  vec3 a = pow(uColor, vec3(2.2)), emis = vec3(0);
  float rough = 0.8, bump = 0.0, scale = 1.0;
  bool paint = false, skin = false;
  vec2 uv = abs(n.y)>0.6 ? vW.xz : (abs(n.x)>abs(n.z) ? vW.zy : vW.xy);
  if(uMat==1){ a *= 0.7+0.6*noise(uv*9.0); rough = 0.45+0.5*noise(uv*0.6); bump=0.25; scale=14.0; }
  else if(uMat==2){ // طينة وحجر وشبابيك بإطارات وأباجورات
    float f1 = fbm(uv*0.7), f2 = fbm(uv*9.0);
    a *= (0.88+0.22*f1)*(0.93+0.14*f2); rough = 0.93; bump = 0.08; scale = 14.0;
    if(abs(n.y)<0.5){
      bool zf = abs(n.x)>abs(n.z);
      float W = zf ? vX.z : vX.x, u = (zf ? vL.z : vL.x) + W*0.5, H = vX.y, yb = vL.y + H*0.5;
      a *= 1.0 - 0.3*smoothstep(0.52,0.85, noise(vec2(uv.x*3.5, uv.y*0.3)))*f1;
      if(yb<3.1){
        vec2 b = uv*vec2(1.3,2.7); b.x += step(1.0,mod(b.y,2.0))*0.5;
        float m = step(0.035,fract(b.x))*step(0.07,fract(b.y));
        a = mix(a, vec3(0.36,0.3,0.21)*(0.7+0.55*hash(floor(b)))*(0.85+0.3*f2), 0.85)*(0.65+0.35*m);
        a *= 0.65+0.35*smoothstep(0.0,0.7,yb); rough = 0.85; bump = 0.2; scale = 9.0;
      } else {
        float cols = max(floor(W/1.85),1.0), cw = W/cols, id = floor(u/cw), x = (fract(u/cw)-0.5)*cw;
        float fl = floor((yb-3.1)/2.3), y = yb-3.1-fl*2.3-1.2, px = abs(x);
        if(3.1+(fl+1.0)*2.3 < H+0.2){
          float key = id + floor(vW.x*0.17)*7.0 + floor(vW.z*0.17)*13.0 + (zf?31.0:0.0);
          float r = hash(vec2(key,fl)), r2 = hash(vec2(fl+5.3,key));
          float tone = hash(floor(vW.xz*0.17));
          vec3 wood = tone<0.3 ? vec3(0.03,0.11,0.08) : tone<0.55 ? vec3(0.025,0.07,0.14) : tone<0.8 ? vec3(0.11,0.05,0.022) : vec3(0.55,0.52,0.45);
          if(px<0.48 && abs(y)<0.74){
            bump = 0.0;
            if(px>0.41 || abs(y)>0.66 || px<0.022 || abs(y-0.24)<0.022){ a = wood; rough = 0.6; }
            else {
              a = vec3(0.012,0.022,0.035) + vec3(0.02,0.03,0.04)*smoothstep(-0.6,0.7,y+x*0.6); rough = 0.06;
              if(r2>0.6 && x*(r>0.5?1.0:-1.0)>0.05){ a = vec3(0.3,0.24,0.17)*(0.7+0.3*sin(x*55.0)); rough = 0.8; }
              if(hash(vec2(key+2.0,fl+9.0))>0.55) emis = vec3(2.4,1.45,0.55)*uNight;
            }
            if(y>0.55) a *= 0.55;
          } else if(px>0.5 && px<0.82 && abs(y)<0.72 && r<0.5){
            a = wood*(fract(y*14.0)<0.3 ? 0.35 : 1.0); rough = 0.65; bump = 0.0;
          } else if(px<0.6 && y>0.74 && y<0.9){ a = vec3(0.5,0.45,0.34)*(0.9+0.2*f2); }
          else if(px<0.62 && y<-0.74 && y>-0.86){ a = vec3(0.55,0.5,0.4); }
          else if(px<0.55 && y<=-0.86){ a *= 0.72+0.28*smoothstep(0.0,0.3,-0.86-y); }
          else if(px<0.54 && abs(y)<0.8) a *= 0.6;
        }
      }
    }
  }
  else if(uMat==3){ a = mix(a, a*0.22, step(0.62,fract(vW.y*0.9))); a *= 0.8+0.4*fbm(uv*3.0); rough=0.6; bump=0.1; scale=5.0; }
  else if(uMat==4){ a *= 0.9+0.2*fbm((vL.xy+vL.z)*90.0); rough=0.55; }
  else if(uMat==5){ float f1 = fbm(vL.xy*14.0+vL.z*9.0); a *= 0.8+0.25*noise((vL.xy+vL.z)*140.0)+0.15*f1;
    n = normalize(n + (vec3(f1, noise(vL.yz*30.0), noise(vL.zx*30.0))-0.5)*0.22); rough=0.9; }
  else if(uMat==6){ rough=0.18; }
  else if(uMat==14){ float f1 = fbm(vW.xz*0.12), f2 = fbm(vW.xz*0.9+vW.y*0.7);
    a = mix(a, vec3(0.055,0.075,0.022), smoothstep(0.45,0.7,f1)*smoothstep(0.55,0.95,n.y));
    a *= 0.65+0.7*f2; a *= 0.85+0.3*noise(vec2(vW.y*1.7+f1*4.0, 0.5));
    n = normalize(n + (vec3(noise(vW.xy*0.8), f2, noise(vW.zy*0.8))-0.5)*0.5); rough=0.95; }
  else if(uMat==18||uMat==19){ // جسم ووجه الشخصيات
    if(uArms>0.5 && vX.x<0.5) discard;
    a = pow(texture(uSkin, vT).rgb, vec3(2.2))*1.12;
    vec3 d1 = dFdx(vW), d2 = dFdy(vW); vec2 t1 = dFdx(vT), t2 = dFdy(vT);
    vec3 p2 = cross(d2,n), p1 = cross(n,d1), T = p2*t1.x+p1*t2.x, B = p2*t1.y+p1*t2.y;
    float k = max(dot(T,T), dot(B,B));
    if(k>1e-20){ vec3 m = texture(uNorm, vT).rgb*2.0-1.0; m.xy *= vec2(0.85,-0.85);
      n = normalize(mat3(T*inversesqrt(k), B*inversesqrt(k), n)*m); }
    skin = uMat==19; rough = skin ? 0.6 : 0.86;
  }
  else if(uMat==20){ vec4 t = texture(uSkin, vT, -0.5); if(t.a<0.35) discard; a = pow(t.rgb, vec3(2.2)); rough = 0.75; }
  else if(uMat==16){ float g = noise(vec2(atan(vL.x,vL.z)*46.0, vL.y*55.0)); a *= 0.55+0.9*g; rough=0.82;
    n = normalize(n + (vec3(g, noise(vL.xy*300.0), noise(vL.zy*300.0))-0.5)*0.45); }
  else if(uMat==7){ rough=0.05; }
  else if(uMat==17){
    float hw = 0.91*(1.0-0.2*clamp((vL.y-0.95)/0.6,0.0,1.0));
    float za = 1.02-1.25*(vL.y-1.01), zc = -1.62+1.6*(vL.y-1.06);
    bool side = abs(vL.x) > 0.86*hw;
    bool chrome = vL.y>=1.015 && vL.y<1.04;
    paint = (vL.y>1.49 && vL.z<0.36 && vL.z>-1.0) || vL.y<1.015 ||
            (side && (abs(vL.z-za)<0.055 || (vL.z<zc+0.17 && vL.z>zc-0.2) || abs(vL.z+0.27)<0.045));
    if(chrome && side){ a = vec3(0.55); rough = 0.1; } else if(paint) rough = 0.18; else { a = vec3(0.004,0.007,0.011); rough = 0.05; }
  }
  else if(uMat==22){
    vec3 q = vL; float ax = abs(q.x);
    paint = true; rough = 0.2;
    float arch = min(length(q.zy-vec2(-1.5,0.4)), length(q.zy-vec2(1.52,0.4)));
    if(q.y<0.5 || (arch<0.525 && ax>0.7)){ paint = false; a = vec3(0.006)*(0.8+0.4*noise(q.zy*60.0)); rough = 0.75; }
    else if(ax>0.82 && q.y<1.04){
      if(abs(q.z-0.98)<0.007 || abs(q.z+0.2)<0.007 || (abs(q.z+1.02)<0.007 && q.y>0.86) || abs(q.y-0.56)<0.006) { a *= 0.08; rough = 0.6; }
      if(q.y>0.8 && q.y<0.84) a *= 1.35;
      if(q.y<0.64) a *= 0.7;
    }
    if(q.z>1.15 && q.z<2.25 && q.y>0.82 && abs(ax-0.6)<0.007) a *= 0.2;
    if(q.z>2.22){
      if(ax<0.4 && q.y>0.5 && q.y<0.75){ paint = false; a = fract(q.y*26.0)<0.3 ? vec3(0.45) : vec3(0.008); rough = 0.25;
        if(ax>0.37 || q.y>0.725) { a = vec3(0.6); rough = 0.15; } }
      else if(ax>0.47 && q.y>0.64 && q.y<0.8){ paint = false; a = vec3(0.55,0.6,0.65)*(0.5+0.5*step(0.4,fract(ax*14.0))); rough = 0.04; }
    }
    if(q.z<-2.22){
      if(ax>0.4 && q.y>0.76 && q.y<0.96){ paint = false; a = vec3(0.25,0.004,0.004); rough = 0.08; emis = vec3(0.6,0.01,0.01)*uNight; }
      else if(q.y<0.62){ paint = false; a = vec3(0.008); rough = 0.6; }
    }
  }
  else if(uMat==9){ o = vec4(a*mix(1.0,4.5,uNight)*0.25, 1.0); return; }
  else if(uMat==10){ float g = fbm(uv*0.35); a *= (0.55+0.55*fbm(uv*2.5))*(0.75+0.5*g); a = mix(a, a*vec3(0.7,0.95,0.5), smoothstep(0.45,0.7,g)); if(noise(uv*14.0)>0.78) a*=1.45; bump=0.5; scale=6.0; }
  else if(uMat==11){ vec2 f=fract(uv*0.8); float m=step(0.03,f.x)*step(0.03,f.y);
    a *= (0.6+0.4*m)*(0.85+0.3*fbm(uv*1.5)); rough = 0.3+0.5*noise(uv*0.4); bump=0.07; scale=8.0; }
  else if(uMat==12){ a *= 0.6+0.8*noise(uv*9.0); }
  if(bump>0.0){
    float h = noise(uv*scale);
    vec3 g = abs(n.y)>0.6 ? vec3(noise(uv*scale+vec2(0.15,0))-h, 0.0, noise(uv*scale+vec2(0,0.15))-h)
           : (abs(n.x)>abs(n.z) ? vec3(0.0, noise(uv*scale+vec2(0,0.15))-h, noise(uv*scale+vec2(0.15,0))-h)
                                : vec3(noise(uv*scale+vec2(0.15,0))-h, noise(uv*scale+vec2(0,0.15))-h, 0.0));
    n = normalize(n - g*bump*3.0);
  }
  bool water = uMat==8 || uMat==13;
  if(water){
    vec2 p = vW.xz*(uMat==8?2.2:0.7);
    n = normalize(vec3(noise(p+uTime*0.7)-noise(p-uTime*0.5+7.0), 4.0, noise(p*1.3-uTime*0.6)-noise(p+uTime*0.4+3.0)));
    rough = 0.05;
  }
  if(uMat==4) skin = true;
  float sh = shadow(), nl = dot(n,uSun);
  vec3 diff = vec3(max(nl,0.0))*sh;
  if(skin) diff = vec3(max((nl+0.35)/1.35,0.0))*mix(0.4,1.0,sh) + vec3(0.12,0.025,0.012)*(1.0-smoothstep(0.0,0.6,abs(nl)))*mix(0.4,1.0,sh);
  vec3 amb = mix(vec3(0.16,0.12,0.09), uSky*0.75, n.y*0.5+0.5);
  float ao = mix(0.55, 1.0, smoothstep(0.0, 1.8, vW.y));
  if(uMat==8||uMat==11||uMat==1||uMat==10) ao = 1.0;
  vec3 h = normalize(uSun+v);
  float spec = pow(max(dot(n,h),0.0), mix(300.0,6.0,rough))*(1.0-rough)*1.6;
  vec3 col = a*(amb*ao + uSunCol*diff) + uSunCol*spec*sh;
  float fres = pow(1.0-max(dot(n,v),0.0), 4.0);
  if(uMat==4||uMat==5) col += uSky*fres*0.22; else if(uMat==19||uMat==18) col += uSky*fres*0.1;
  if(uMat==6||uMat==7||uMat==17||(uMat==22&&paint)){ // انعكاس البيئة على الدهان والزجاج
    vec3 r = reflect(-v,n);
    vec3 env = r.y>0.0 ? mix(uSky*1.3+uSunCol*0.12, uSky*0.55, r.y) : vec3(0.05,0.04,0.03)*(0.4+uSunCol);
    env += uSunCol*pow(max(dot(r,uSun),0.0),60.0)*0.8;
    if(uMat==6||paint) env *= mix(vec3(1.0), a*2.0+0.2, 0.6);
    col = mix(col, env, uMat==7 ? 0.35+0.6*fres : (uMat==17&&!paint) ? 0.18+0.55*fres : 0.05+0.4*fres);
  }
  if(water){
    vec3 mirror = uMat==8 ? texture(uRefl, gl_FragCoord.xy/uRes + n.xz*0.04).rgb*4.0 : uSky;
    vec2 p = vW.xz*3.0;
    float c = 1.0-abs(noise(p+uTime)-noise(p*1.4-uTime*0.8));
    col = col*0.6 + vec3(0.25,0.7,0.8)*pow(c,9.0)*0.35*(0.3+sh);
    col = mix(col, mirror, clamp(0.2+fres*0.8,0.0,1.0)) + uSunCol*spec*sh;
  }
  // مصابيح الشوارع ليلًا
  if(uNight>0.1){
    vec2 q = vec2(mod(vW.x,12.0)-6.0, abs(vW.z)-18.0);
    if(abs(vW.x)<22.0 && vW.y>-1.0) col += a*vec3(4.0,2.4,0.9)*exp(-(dot(q,q)+(vW.y-3.6)*(vW.y-3.6)*0.6)*0.055)*uNight;
    col += emis;
  }
  if(uHead.w>0.5){ // ضوء السيارة الأمامي
    vec3 L = vW-uHead.xyz; float dl = length(L); L /= dl;
    float cone = smoothstep(0.82,0.95,dot(L,uHeadDir));
    col += a*vec3(9.0,7.6,5.2)*cone*max(dot(n,-L),0.15)/(1.0+dl*dl*0.035)*(0.3+uNight);
  }
  float d = length(vW-uEye);
  float fog = 1.0-exp(-max(d-14.0,0.0)*0.0042*exp(-max(vW.y,0.0)*0.025));
  vec3 fc = uSky + uSunCol*pow(max(dot(-v,uSun),0.0),8.0)*0.3;
  o = vec4(mix(col, fc, fog)*0.25, 1.0);
}"""

private const val POST_VS = """#version 300 es
out vec2 uv; void main(){ uv = vec2((gl_VertexID<<1)&2, gl_VertexID&2); gl_Position = vec4(uv*2.0-1.0,0,1); }"""

private const val POST_FS = """#version 300 es
precision highp float; in vec2 uv; out vec4 o;
uniform sampler2D uTex; uniform mat4 uInv; uniform vec3 uSun, uSunCol, uSky, uEye; uniform float uTime, uNight;
""" + NOISE + """
void main(){
  vec4 s = textureLod(uTex, uv, 0.0);
  vec3 c = s.rgb*4.0;
  { // تنعيم الحواف
    vec2 px = 0.75/vec2(textureSize(uTex,0));
    vec3 n1 = textureLod(uTex,uv+vec2(px.x,px.y),0.0).rgb*4.0, n2 = textureLod(uTex,uv-px,0.0).rgb*4.0;
    vec3 n3 = textureLod(uTex,uv+vec2(-px.x,px.y),0.0).rgb*4.0, n4 = textureLod(uTex,uv+vec2(px.x,-px.y),0.0).rgb*4.0;
    if(length(n1-n2)+length(n3-n4)>0.25) c = c*0.4+(n1+n2+n3+n4)*0.15;
  }
  if(s.a < 0.5){
    vec4 f = uInv*vec4(uv*2.0-1.0, 1.0, 1.0);
    vec3 d = normalize(f.xyz/f.w - uEye);
    vec3 horizon = uSky + uSunCol*(0.06+0.16*pow(max(dot(d,uSun),0.0),3.0));
    c = mix(horizon, uSky*vec3(0.4,0.55,0.85), pow(clamp(d.y*1.8,0.0,1.0),0.6));
    float sd = max(dot(d,uSun),0.0);
    c += uSunCol*(pow(sd,900.0)*5.0 + pow(sd,8.0)*0.15);
    if(d.y>0.02){
      vec2 p = d.xz/(d.y+0.15)*2.0 + uTime*0.01;
      float k = fbm(p*1.3)*0.7+fbm(p*4.0)*0.3; c = mix(c, uSunCol*(0.2+0.35*fbm(p*2.6+3.0))+uSky*0.8, smoothstep(0.5,0.78,k)*smoothstep(0.02,0.2,d.y));
      c += step(0.994, hash(floor(d.xz/(d.y+0.3)*200.0)))*uNight*0.8;
    }
  }
  vec3 bloom = vec3(0);
  for(int l=2;l<=5;l++){
    vec2 t = exp2(float(l))/vec2(textureSize(uTex,0));
    for(int i=0;i<4;i++){
      vec2 off = vec2(i%2==0?-0.5:0.5, i<2?-0.5:0.5)*t;
      bloom += max(textureLod(uTex, uv+off, float(l)).rgb*4.0-1.6, 0.0);
    }
  }
  c += bloom*0.06;
  c = clamp((c*(2.51*c+0.03))/(c*(2.43*c+0.59)+0.14), 0.0, 1.0);
  c = pow(c, vec3(1.0/2.2));
  float lum = dot(c, vec3(0.3,0.59,0.11));
  c = mix(vec3(lum), c, 1.08);
  c *= mix(vec3(0.94,0.98,1.06), vec3(1.05,1.0,0.93), smoothstep(0.15,0.75,lum));
  c *= 1.0 - 0.55*pow(length(uv-0.5)*1.25, 2.5);
  o = vec4(c + (hash(uv*913.0+fract(uTime))-0.5)*0.022, 1.0);
}"""

class Gfx(private val game: Game, private val assets: AssetManager, private val progress: (Int, String?) -> Unit) : GLSurfaceView.Renderer, Sink {
    private val vaos = IntArray(MESHES)
    private val counts = IntArray(MESHES)
    private var main = 0
    private var depth = 0
    private var skin = 0
    private var skinDepth = 0
    private var lowPoly = false
    private var post = 0
    private val locs = HashMap<String, Int>()
    private var w = 1
    private var h = 1
    private var rw = 1
    private var rh = 1
    private val scene = IntArray(3) // fbo, tex, depth
    private val refl = IntArray(3)
    private var shadowFbo = 0
    private var shadowTex = 0
    private var scale = -1
    private var shadowPass = false
    private var last = 0L
    private var failed = false
    private val pen = Pen(this)
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val light = FloatArray(16)
    private val inv = FloatArray(16)
    private val tmp = FloatArray(16)
    private var uM = 0
    private var uColor = -1
    private var uMat = -1

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        locs.clear(); scale = -1; failed = false
        try {
            progress(8, null)
            main = program(VS, FS); depth = program(DEPTH_VS, DEPTH_FS); post = program(POST_VS, POST_FS)
            progress(22, null)
            skin = program(SKIN_VS, FS); skinDepth = program(SKIN_DEPTH_VS, DEPTH_FS)
            for (i in 0 until MESHES) mesh(i, buildMesh(i))
            progress(30, null)
            Humans.load(assets) { progress(30 + (it * 65).toInt(), null) }
            shadowTex = texture(G.GL_DEPTH_COMPONENT24, 2048, 2048, G.GL_LINEAR)
            G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_COMPARE_MODE, G.GL_COMPARE_REF_TO_TEXTURE)
            shadowFbo = gen { G.glGenFramebuffers(1, it, 0) }
            G.glBindFramebuffer(G.GL_FRAMEBUFFER, shadowFbo)
            G.glFramebufferTexture2D(G.GL_FRAMEBUFFER, G.GL_DEPTH_ATTACHMENT, G.GL_TEXTURE_2D, shadowTex, 0)
            G.glDrawBuffers(1, intArrayOf(G.GL_NONE), 0)
            G.glReadBuffer(G.GL_NONE)
            scene.fill(0); refl.fill(0)
            progress(100, null)
        } catch (e: Exception) {
            failed = true
            Log.e("Sham", "GL init", e)
            progress(0, "جهازك ما قدر يشغّل الرسوميات:\n${e.message}")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height; scale = -1 }

    private fun gen(f: (IntArray) -> Unit) = IntArray(1).also(f)[0]

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = G.glCreateShader(type)
            G.glShaderSource(s, src); G.glCompileShader(s)
            val ok = gen { G.glGetShaderiv(s, G.GL_COMPILE_STATUS, it, 0) }
            if (ok == 0) throw RuntimeException(G.glGetShaderInfoLog(s))
            return s
        }
        val p = G.glCreateProgram()
        G.glAttachShader(p, shader(G.GL_VERTEX_SHADER, vs))
        G.glAttachShader(p, shader(G.GL_FRAGMENT_SHADER, fs))
        G.glLinkProgram(p)
        if (gen { G.glGetProgramiv(p, G.GL_LINK_STATUS, it, 0) } == 0) throw RuntimeException(G.glGetProgramInfoLog(p))
        return p
    }

    private fun loc(p: Int, n: String) = locs.getOrPut("$p$n") { G.glGetUniformLocation(p, n) }

    private fun texture(format: Int, tw: Int, th: Int, filter: Int, levels: Int = 1): Int {
        val t = gen { G.glGenTextures(1, it, 0) }
        G.glBindTexture(G.GL_TEXTURE_2D, t)
        G.glTexStorage2D(G.GL_TEXTURE_2D, levels, format, tw, th)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_MIN_FILTER, if (levels > 1) G.GL_LINEAR_MIPMAP_LINEAR else filter)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_MAG_FILTER, filter)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_WRAP_S, G.GL_CLAMP_TO_EDGE)
        G.glTexParameteri(G.GL_TEXTURE_2D, G.GL_TEXTURE_WRAP_T, G.GL_CLAMP_TO_EDGE)
        return t
    }

    private fun target(t: IntArray, tw: Int, th: Int, levels: Int) {
        if (t[0] != 0) {
            G.glDeleteFramebuffers(1, t, 0); G.glDeleteTextures(1, t, 1); G.glDeleteRenderbuffers(1, t, 2)
        }
        t[1] = texture(G.GL_RGB10_A2, tw, th, G.GL_LINEAR, levels)
        t[2] = gen { G.glGenRenderbuffers(1, it, 0) }
        G.glBindRenderbuffer(G.GL_RENDERBUFFER, t[2])
        G.glRenderbufferStorage(G.GL_RENDERBUFFER, G.GL_DEPTH_COMPONENT24, tw, th)
        t[0] = gen { G.glGenFramebuffers(1, it, 0) }
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, t[0])
        G.glFramebufferTexture2D(G.GL_FRAMEBUFFER, G.GL_COLOR_ATTACHMENT0, G.GL_TEXTURE_2D, t[1], 0)
        G.glFramebufferRenderbuffer(G.GL_FRAMEBUFFER, G.GL_DEPTH_ATTACHMENT, G.GL_RENDERBUFFER, t[2])
    }

    private fun resize() {
        scale = game.save.quality
        // 0 = خفيفة، 1 = عالية، 2 = كاملة
        val f = min(floatArrayOf(0.55f, 0.8f, 1f)[scale], 2560f / w)
        rw = max(1, (w * f).toInt()); rh = max(1, (h * f).toInt())
        var levels = 1
        while (levels < 6 && (min(rw, rh) shr levels) > 0) levels++
        target(scene, rw, rh, levels)
        target(refl, rw, rh, 1)
    }

    private fun mesh(i: Int, m: MeshData) {
        val vb = ByteBuffer.allocateDirect(m.v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(m.v); vb.position(0)
        val ib = ByteBuffer.allocateDirect(m.i.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(m.i); ib.position(0)
        vaos[i] = gen { G.glGenVertexArrays(1, it, 0) }
        G.glBindVertexArray(vaos[i])
        val buf = IntArray(2)
        G.glGenBuffers(2, buf, 0)
        G.glBindBuffer(G.GL_ARRAY_BUFFER, buf[0])
        G.glBufferData(G.GL_ARRAY_BUFFER, m.v.size * 4, vb, G.GL_STATIC_DRAW)
        G.glBindBuffer(G.GL_ELEMENT_ARRAY_BUFFER, buf[1])
        G.glBufferData(G.GL_ELEMENT_ARRAY_BUFFER, m.i.size * 2, ib, G.GL_STATIC_DRAW)
        G.glEnableVertexAttribArray(0); G.glVertexAttribPointer(0, 3, G.GL_FLOAT, false, 28, 0)
        G.glEnableVertexAttribArray(1); G.glVertexAttribPointer(1, 3, G.GL_FLOAT, false, 28, 12)
        G.glEnableVertexAttribArray(2); G.glVertexAttribPointer(2, 1, G.GL_FLOAT, false, 28, 24)
        G.glBindVertexArray(0)
        counts[i] = m.i.size
    }

    override fun draw(mesh: Int, m: FloatArray, color: Int, mat: Int) {
        if (shadowPass && (mat == POOL || mat == SEA || mat == GLOW || mesh == GRASS || mesh == TERRAIN)) return
        G.glUniformMatrix4fv(uM, 1, false, m, 0)
        if (!shadowPass) {
            G.glUniform3f(uColor, (color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f, (color and 255) / 255f)
            G.glUniform1i(uMat, mat)
        }
        G.glBindVertexArray(vaos[mesh])
        G.glDrawElements(G.GL_TRIANGLES, counts[mesh], G.GL_UNSIGNED_SHORT, 0)
    }

    override fun human(body: Body) {
        val av = Humans.avatars[body.model]
        val p = if (shadowPass) skinDepth else skin
        G.glUseProgram(p)
        G.glUniform4fv(loc(p, "uBones"), BONES * 3, body.palette, 0)
        if (!shadowPass) G.glUniform1f(loc(p, "uArms"), if (body.armsOnly) 1f else 0f)
        for (s in 0..2) {
            // الأذرع من قسم الجسم فقط، والشعر ما بيدخل بالظل
            if (av.counts[s] == 0 || (body.armsOnly && s != 0) || (shadowPass && s == 2)) continue
            if (!shadowPass) {
                G.glActiveTexture(G.GL_TEXTURE2); G.glBindTexture(G.GL_TEXTURE_2D, av.color[s])
                G.glActiveTexture(G.GL_TEXTURE3); G.glBindTexture(G.GL_TEXTURE_2D, av.normal[s])
                G.glUniform1i(loc(p, "uMat"), CHARACTER + s)
            }
            G.glBindVertexArray(av.vaos[s])
            G.glDrawElements(G.GL_TRIANGLES, av.counts[s], G.GL_UNSIGNED_SHORT, 0)
        }
        G.glUseProgram(if (shadowPass) depth else main)
    }

    private fun drawScene(eyeX: Float, eyeZ: Float, skipWater: Boolean) {
        val lobby = game.mode == Mode.LOBBY
        if (game.mode != Mode.BUS) for (o in (if (lobby) game.vista else game.world).objs) {
            if (skipWater && (o.mat == POOL || o.mesh == GRASS)) continue
            val dx = o.m[12] - eyeX
            val dz = o.m[14] - eyeZ
            val far = if (o.mesh == GRASS) 26f else 75f + o.r
            if (lobby || o.r > 3.5f || dx * dx + dz * dz < far * far) draw(o.mesh, o.m, o.color, o.mat)
        }
        game.draw(pen)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        if (failed) return
        game.update(dt)
        if (scale != game.save.quality) resize()

        val t = game.save.time
        val sun = when (t) { 0 -> floatArrayOf(0.45f, 0.72f, 0.5f); 1 -> floatArrayOf(0.66f, 0.36f, -0.3f); else -> floatArrayOf(-0.35f, 0.75f, 0.4f) }
        val len = sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2])
        for (i in 0..2) sun[i] /= len
        val sunCol = when (t) { 0 -> floatArrayOf(2.3f, 2.05f, 1.7f); 1 -> floatArrayOf(3.0f, 1.75f, 0.8f); else -> floatArrayOf(0.1f, 0.14f, 0.28f) }
        val sky = when (t) { 0 -> floatArrayOf(0.36f, 0.52f, 0.78f); 1 -> floatArrayOf(0.2f, 0.25f, 0.36f); else -> floatArrayOf(0.007f, 0.012f, 0.03f) }
        val glow = floatArrayOf(0f, 0.45f, 1f)[t]
        val c = game.camera()
        val bus = game.mode == Mode.BUS
        val lobby = game.mode == Mode.LOBBY
        val cx = if (bus || lobby) 0f else game.player.x
        val cz = if (bus || lobby) 0f else game.player.z
        Matrix.orthoM(proj, 0, -26f, 26f, -26f, 26f, 1f, 130f)
        Matrix.setLookAtM(view, 0, cx + sun[0] * 60, sun[1] * 60, cz + sun[2] * 60, cx, 0f, cz, 0f, 1f, 0f)
        Matrix.multiplyMM(light, 0, proj, 0, view, 0)

        // 1) الظلال
        shadowPass = true
        lowPoly = true
        G.glEnable(G.GL_DEPTH_TEST)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, shadowFbo)
        G.glViewport(0, 0, 2048, 2048)
        G.glClear(G.GL_DEPTH_BUFFER_BIT)
        for (p in intArrayOf(skinDepth, depth)) {
            G.glUseProgram(p)
            G.glUniformMatrix4fv(loc(p, "uVP"), 1, false, light, 0)
        }
        uM = loc(depth, "uM")
        // سقف الباص يحجب الشمس، لذلك لا ظلال داخله
        if (!bus) drawScene(cx, cz, true)
        shadowPass = false
        lowPoly = false

        Matrix.perspectiveM(proj, 0, if (lobby) 40f else if (game.view == 1 && game.mode == Mode.PLAY) 70f else 55f, w.toFloat() / h, 0.08f, 600f)
        Matrix.setLookAtM(view, 0, c[0], c[1], c[2], c[3], c[4], c[5], 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        val car = game.car
        val fx = sin(car.yaw); val fz = cos(car.yaw)
        G.glActiveTexture(G.GL_TEXTURE0); G.glBindTexture(G.GL_TEXTURE_2D, shadowTex)
        for (p in intArrayOf(skin, main)) {
            G.glUseProgram(p)
            G.glUniform4f(loc(p, "uHead"), car.x + fx * 2.3f, 0.75f, car.z + fz * 2.3f, if (game.lights && game.mode == Mode.PLAY) 1f else 0f)
            G.glUniform3f(loc(p, "uHeadDir"), fx * 0.985f, -0.17f, fz * 0.985f)
            G.glUniformMatrix4fv(loc(p, "uLight"), 1, false, light, 0)
            G.glUniform3fv(loc(p, "uSun"), 1, sun, 0)
            G.glUniform3fv(loc(p, "uSunCol"), 1, sunCol, 0)
            G.glUniform3fv(loc(p, "uSky"), 1, sky, 0)
            G.glUniform1f(loc(p, "uTime"), game.time)
            G.glUniform1f(loc(p, "uNight"), glow)
            G.glUniform2f(loc(p, "uRes"), rw.toFloat(), rh.toFloat())
            G.glUniform1i(loc(p, "uShadow"), 0)
            G.glUniform1i(loc(p, "uRefl"), 1)
            G.glUniform1i(loc(p, "uSkin"), 2)
            G.glUniform1i(loc(p, "uNorm"), 3)
        }
        uM = loc(main, "uM"); uColor = loc(main, "uColor"); uMat = loc(main, "uMat")
        // يضبط الكاميرا للبرنامجين
        fun eye(m: FloatArray, x: Float, y: Float, z: Float, clip: Float) {
            for (p in intArrayOf(skin, main)) {
                G.glUseProgram(p)
                G.glUniformMatrix4fv(loc(p, "uVP"), 1, false, m, 0)
                G.glUniform3f(loc(p, "uEye"), x, y, z)
                G.glUniform1f(loc(p, "uClip"), clip)
            }
        }
        G.glClearColor(sky[0] * 0.25f, sky[1] * 0.25f, sky[2] * 0.25f, 0f)
        G.glViewport(0, 0, rw, rh)

        // 2) الانعكاس المستوي لماء البحرة
        G.glActiveTexture(G.GL_TEXTURE1); G.glBindTexture(G.GL_TEXTURE_2D, 0)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, refl[0])
        G.glClear(G.GL_COLOR_BUFFER_BIT or G.GL_DEPTH_BUFFER_BIT)
        if (!bus && !lobby && hypot(c[0], c[2]) < 14f) {
            Matrix.setIdentityM(tmp, 0)
            Matrix.translateM(tmp, 0, 0f, 0.7f, 0f)
            Matrix.scaleM(tmp, 0, 1f, -1f, 1f)
            Matrix.multiplyMM(inv, 0, vp, 0, tmp, 0)
            eye(inv, c[0], 0.7f - c[1], c[2], 0.36f)
            lowPoly = true
            drawScene(c[0], c[2], true)
            lowPoly = false
        }

        // 3) المشهد
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, scene[0])
        G.glClear(G.GL_COLOR_BUFFER_BIT or G.GL_DEPTH_BUFFER_BIT)
        G.glActiveTexture(G.GL_TEXTURE1); G.glBindTexture(G.GL_TEXTURE_2D, refl[1])
        eye(vp, c[0], c[1], c[2], -1000f)
        drawScene(c[0], c[2], false)

        // 4) التوهج و ACES
        G.glDisable(G.GL_DEPTH_TEST)
        G.glBindVertexArray(0)
        G.glActiveTexture(G.GL_TEXTURE0); G.glBindTexture(G.GL_TEXTURE_2D, scene[1])
        G.glGenerateMipmap(G.GL_TEXTURE_2D)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER, 0)
        G.glViewport(0, 0, w, h)
        G.glUseProgram(post)
        Matrix.invertM(inv, 0, vp, 0)
        G.glUniform1i(loc(post, "uTex"), 0)
        G.glUniformMatrix4fv(loc(post, "uInv"), 1, false, inv, 0)
        G.glUniform3fv(loc(post, "uSun"), 1, sun, 0)
        G.glUniform3fv(loc(post, "uSunCol"), 1, sunCol, 0)
        G.glUniform3fv(loc(post, "uSky"), 1, sky, 0)
        G.glUniform3f(loc(post, "uEye"), c[0], c[1], c[2])
        G.glUniform1f(loc(post, "uTime"), game.time)
        G.glUniform1f(loc(post, "uNight"), if (t == 2) 1f else 0f)
        G.glDrawArrays(G.GL_TRIANGLES, 0, 3)
    }
}
