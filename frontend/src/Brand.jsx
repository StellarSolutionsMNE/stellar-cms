export function Brand() {
  return <div className="brand"><svg viewBox="0 0 44 44" width="38" height="38" aria-hidden="true">
    <path fill="currentColor" d="M20 1Q22 20 41 22Q22 24 20 43Q18 24 0 22Q18 20 20 1Z" />
    <path fill="currentColor" d="M35 0Q36 8 44 9Q36 10 35 18Q34 10 26 9Q34 8 35 0Z"/>
  </svg><span>Stellar <b>CMS</b></span></div>
}

export function Skyline() {
  const wave = (n, h) => Array.from({length: 51}, (_, i) => {
    const x = i * 16 - 20
    const y = h + 65 * Math.sin((x / 155) + n) + 34 * Math.cos(x / 79 + 2 * n)
      + (Math.sin(x * .69 + n) + Math.cos(x * .14)) * 5
    return [x, y]
  })
  return <svg className="skyline" aria-hidden="true" viewBox="0 0 760 940" preserveAspectRatio="xMidYMid slice">
    <defs>
      <linearGradient id="sky" x2="0.2" y2="1">
        <stop stopColor="#12102f" /><stop offset=".39" stopColor="#362573"/>
        <stop offset=".65" stopColor="#845ccd"/><stop offset=".76" stopColor="#ed998f"/>
      </linearGradient>
      <radialGradient id="haze"><stop stopColor="#ffcfb6" stopOpacity=".8"/><stop offset="1" stopColor="#fc9aac" stopOpacity="0"/></radialGradient>
      <linearGradient id="sun" x2=".19" y2="1">
        <stop stopColor="#fff4c1"/><stop offset=".46" stopColor="#ffc093"/><stop offset="1" stopColor="#ff7184"/>
      </linearGradient>
      <linearGradient id="shade" x2=".12" y2=".94">
        <stop stopColor="#f0a0bc"/><stop offset=".26" stopColor="#b66fb9"/>
        <stop offset=".64" stopColor="#543793"/><stop offset="1" stopColor="#29205e"/>
      </linearGradient>
      <linearGradient id="ink" x2=".6" y2="1">
        <stop stopColor="#36205e"/><stop offset="1" stopColor="#100f2c"/>
      </linearGradient>
      <filter id="grain">
        <feTurbulence type="fractalNoise" baseFrequency=".82" numOctaves="3" stitchTiles="stitch"/>
        <feColorMatrix type="saturate" values="0"/>
      </filter>
      <path id="glint" d="M0 -14 Q1 -1 10 0 Q1 1 0 14 Q-1 1 -10 0 Q-1 -1 0 -14" fill="#fff1dd"/>
    </defs>
    <rect width="760" height="940" fill="url(#sky)"/>
    <ellipse cx="391" cy="540" rx="480" ry="420" fill="url(#haze)"/>
    {Array.from({length: 250}, (_, i) => <circle key={i}
      cx={(Math.sin(783*i+109) + 1)*990 % 760} cy={(Math.cos(113*i)+1)*840 % 655}
      r={.45 + (i % 7)*.15} fill="#ffefd9" opacity={.28 + (i % 4)*.17}/>)}
    <g fill="none" stroke="#e7ccff" strokeWidth=".95" opacity=".5" transform="rotate(-28 398 489)">
      <ellipse cx="398" cy="489" rx="459" ry="206"/>
      <ellipse cx="398" cy="489" rx="560" ry="259" strokeDasharray="2 6"/>
      <ellipse cx="398" cy="489" rx="659" ry="321"/>
      <circle cx="398" cy="489" r="235" strokeDasharray="2 7"/>
    </g>
    <circle cx="395" cy="499" r="173" fill="url(#sun)"/>
    <path d="M46 717 Q112 845 514 662 T780 280" stroke="#ffe9db" opacity=".7" fill="none"/>
    <circle className="satellite" cx="192" cy="287" r="39" fill="url(#shade)" />
    <ellipse className="satellite" cx="192" cy="287" rx="58" ry="11" fill="none" stroke="#ffd7d5" strokeWidth="1.5" transform="rotate(-30 192 287)"/>
    <circle cx="597" cy="224" r="8.5" fill="#ffd1b3"/>
    <use href="#glint" x="531" y="145"/><use href="#glint" x="632" y="359"/>
    <use href="#glint" x="294" y="246"/><use href="#glint" x="129" y="463"/>
    {['#ae68b2','#744aab','#52328e','#302164'].map((fill,i) =>
      <polygon key={i} points={[[0,940], ...wave(2.6 + 2.33*i, 614 + i*43),[760,940]].join(' ')} fill={fill} />)}
    <path fill="url(#ink)" d="M-5 695 C230 634 384 869 790 654 V950 H-5Z"/>
    {Array.from({length:32},(_,i) =>
      <path key={i} d={'M-20 '+(700+i*6)+' C230 '+(632+i*14)+' 384 '+(874+i*4)+' 790 '+(662+i*9)}
        stroke="#b99eff" fill="none" opacity={.31-i*.007} strokeWidth=".95"/>)}
    <rect width="760" height="940" opacity=".17" filter="url(#grain)"/>
  </svg>
}
