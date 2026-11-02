package com.lrtwjhs.lanjuan.core;

/**
 * 单字全拼表：GB2312 汉字区（0xB0A1..0xF7FE）按码位排布，每字固定 6 字符槽位，
 * 运行时由 GBK 码直接算下标，无查找开销。多音字取最常用读法（数据源
 * mozillazg/pinyin-data，去声调、ü 记作 v）。覆盖简体中文常用集，
 * 表体约 40KB 静态字符串，供「智能」模式的全拼匹配使用。
 *
 * 由工具脚本生成，请勿手工编辑单字读法；整表更新请重跑生成脚本。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class PinyinFull {

    private static final char FIRST_HIGH = 0xB0;
    private static final char FIRST_LOW = 0xA1;
    private static final int ROWS = 0xF7 - FIRST_HIGH + 1;
    private static final int COLS = 94;
    private static final int WIDTH = 6;

    /** 每字 6 字符的拼音串，按 GB2312 码位排布；空白槽位为不可编码字 */
    private static final String TABLE = ""
            + "a     a     ai    ai    ai    ai    ai    ai    ai    ai    ai    ai    ai    ai    ai    an    an    an    an    an    an    an    an    an    ang   ang   ang   ao    ao    ao    ao    ao    "
            + "ao    ao    ao    ao    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    ba    bai   bai   bai   bai   bai   bai   bai   bai   ban   ban   "
            + "ban   ban   ban   ban   ban   ban   ban   ban   ban   ban   ban   ban   ban   bang  bang  bang  bang  bang  bang  bang  bang  bang  bang  bang  bang  bao   bao   bao   bao   bo    bao   bao   "
            + "bao   bao   bao   bao   bao   bao   bao   bao   bao   bao   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   bei   ben   ben   ben   ben   beng  beng  beng  "
            + "beng  beng  beng  bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    bi    pi    bi    bi    bi    bi    bian  bian  bian  bian  bian  "
            + "bian  bian  bian  bian  bian  bian  bian  biao  biao  biao  biao  bie   bie   bie   bie   bin   bin   bin   bin   bin   bin   bing  bing  bing  bing  bing  bing  bing  bing  bing  bo    bo    "
            + "bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    bo    po    bo    bu    bo    bu    bu    bu    bu    bu    bu    bu    bu    bu    ca    cai   cai   cai   "
            + "cai   cai   cai   cai   cai   cai   cai   cai   can   can   can   can   can   can   can   cang  cang  cang  cang  cang  cao   cao   cao   cao   cao   ce    ce    ce    ce    ce    ceng  ceng  "
            + "cha   cha   cha   cha   cha   cha   cha   cha   cha   cha   cha   chai  chai  chai  chan  can   chan  chan  chan  chan  chan  chan  chan  chan  chang chang chang chang chang zhang chang chang "
            + "chang chang chang chang chang chao  chao  chao  chao  chao  chao  chao  chao  chao  che   che   che   che   che   che   chen  chen  chen  chen  chen  chen  chen  chen  chen  chen  cheng cheng "
            + "cheng cheng cheng cheng cheng cheng cheng cheng cheng cheng cheng cheng cheng chi   chi   chi   shi   chi   chi   chi   chi   chi   chi   chi   chi   chi   chi   chi   chi   chong chong chong "
            + "chong chong chou  chou  chou  chou  chou  chou  chou  chou  chou  chou  chou  chou  chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chu   chuai chuan "
            + "chuan chuan chuan chuan chuan chuan chuangchuangchuangchuangchuangchuangchui  chui  chui  chui  chui  chun  chun  chun  chun  chun  chun  chun  chuo  chuo  ci    ci    ci    ci    ci    ci    "
            + "ci    ci    ci    ci    ci    ci    cong  cong  cong  cong  cong  cong  cou   cu    cu    cu    cu    cuan  cuan  cuan  cui   cui   cui   cui   cui   cui   cui   cui   cun   cun   cun   cuo   "
            + "cuo   cuo   cuo   cuo   cuo   da    da    da    da    da    da    dai   dai   dai   dai   dai   dai   dai   dai   dai   dai   dai   dai   dan   dan   dan   dan   dan   dan   dan   dan   dan   "
            + "dan   dan   dan   dan   dan   dan   dang  dang  dang  dang  dang  dao   dao   dao   dao   dao   dao   dao   dao   dao   dao   dao   dao   de    de    de    deng  deng  deng  deng  deng  deng  "
            + "deng  di    di    di    di    di    di    di    di    di    di    di    di    di    di    di    di    di    di    di    dian  dian  dian  dian  dian  dian  dian  dian  dian  dian  dian  dian  "
            + "dian  dian  dian  dian  diao  diao  diao  diao  diao  diao  diao  diao  diao  die   die   die   die   die   die   die   ding  ding  ding  ding  ding  ding  ding  ding  ding  diu   dong  dong  "
            + "dong  dong  dong  dong  dong  dong  dong  dong  dou   dou   dou   dou   dou   dou   dou   dou   du    du    du    du    du    du    du    du    du    du    du    du    du    du    duan  duan  "
            + "duan  duan  duan  duan  dui   dui   dui   dui   dun   dun   dun   dun   dun   dun   dun   dun   dun   duo   duo   duo   duo   duo   duo   duo   duo   duo   duo   duo   duo   e     e     e     "
            + "e     e     e     e     e     e     e     e     e     e     en    er    er    er    er    er    er    er    er    fa    fa    fa    fa    fa    fa    fa    fa    fan   fan   fan   fan   fan   "
            + "fan   fan   fan   fan   fan   fan   fan   fan   fan   fan   fan   fan   fang  fang  fang  fang  fang  fang  fang  fang  fang  fang  fang  fei   fei   fei   fei   fei   fei   fei   fei   fei   "
            + "fei   fei   fei   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   fen   feng  feng  feng  feng  feng  feng  feng  feng  feng  feng  feng  feng  feng  feng  "
            + "feng  fu    fou   fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    pu    fu    fu    fu    fu    "
            + "fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    fu    ga    ga    gai   gai   gai   gai   gai   gai   gan   gan   gan   gan   gan   gan   gan   gan   "
            + "gan   gan   gan   gang  gang  gang  gang  gang  gang  gang  gang  gang  gao   gao   gao   gao   gao   gao   gao   gao   gao   gao   ge    ge    ge    ge    ge    ge    ge    ge    ge    ge    "
            + "ge    ha    ge    ge    ge    ge    ge    gei   gen   gen   geng  geng  geng  geng  geng  geng  geng  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  gong  "
            + "gou   gou   gou   gou   gou   gou   gou   gou   gou   gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gu    gua   gua   gua   gua   gua   "
            + "gua   guai  guai  guai  guan  guan  guan  guan  guan  guan  guan  guan  guan  guan  guan  guang guang guang gui   gui   gui   gui   gui   gui   gui   gui   gui   gui   gui   gui   gui   gui   "
            + "gui   gui   gun   gun   gun   guo   guo   guo   guo   guo   guo   ha    hai   hai   hai   hai   hai   hai   hai   han   han   han   han   han   han   han   han   han   han   han   han   han   "
            + "han   han   han   han   han   han   hang  hang  hang  hao   hao   hao   hao   hao   hao   hao   hao   hao   he    he    he    he    he    he    he    he    he    he    hao   he    he    he    "
            + "he    he    he    he    hei   hei   hen   hen   hen   hen   heng  heng  heng  heng  heng  hong  hong  hong  hong  hong  hong  hong  hong  hong  hou   hou   hou   hou   hou   hou   hou   hu    "
            + "hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hu    hua   hua   hua   hua   hua   hua   hua   hua   hua   huai  huai  huai  huai  huai  huan  "
            + "huan  huan  hai   huan  huan  huan  huan  huan  huan  huan  huan  huan  huan  huang huang huang huang huang huang huang huang huang huang huang huang huang huang hui   hui   hui   hui   hui   "
            + "hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hui   hun   hun   hun   hun   hun   hun   huo   huo   huo   huo   huo   huo   huo   huo   huo   huo   "
            + "ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    "
            + "ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    ji    jia   jia   jia   jia   jia   jia   jia   jia   jia   jia   jia   "
            + "jia   jia   jia   jia   jia   jia   jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  kan   jian  "
            + "jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jian  jiang jiang jiang jiang jiang jiang jiang jiang jiang jiang jiang jiang jiang jiao  jiao  jiao  jiao  jiao  "
            + "jiao  jiao  jiao  jiao  jiao  jue   jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jiao  jie   jie   jie   jie   jie   jie   jie   jie   jie   "
            + "ju    jie   jie   jie   jie   jie   jie   jie   jie   jie   ji    jie   jie   jie   jie   jie   jie   jie   jin   jin   jin   jin   jin   jin   jin   jin   jin   jin   jin   jin   jin   jin   "
            + "jin   jin   jin   jin   jin   jin   jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jing  jiong "
            + "jiong jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   jiu   ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    "
            + "ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    ju    juan  juan  juan  juan  juan  juan  juan  jue   jue   jue   jue   jue   jue   jue   jue   jue   jue   jun   jun   jun   jun   "
            + "jun   jun   jun   jun   jun   jun   jun   ka    ka    ka    ge    kai   kai   kai   kai   kai   kan   kan   kan   kan   kan   kan   kang  kang  kang  kang  kang  kang  kang  kao   kao   kao   "
            + "kao   ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ke    ken   ken   ken   ken   keng  keng  kong  kong  kong  kong  kou   kou   kou   kou   ku    ku    "
            + "ku    ku    ku    ku    ku    kua   kua   kua   kua   kua   kuai  kuai  kuai  kuai  kuan  kuan  kuang kuang kuang kuang kuang kuang kuang kuang kui   kui   kui   kui   kui   kui   kui   gui   "
            + "kui   kui   kui   kun   kun   kun   kun   kuo   kuo   kuo   kuo   la    la    la    la    la    la    la    lai   lai   lai   lan   lan   lan   lan   lan   lan   lan   lan   lan   lan   lan   "
            + "lan   lan   lan   lan   lang  lang  lang  lang  lang  lang  lang  lao   lao   lao   lao   lao   lao   lao   lao   lao   lei   le    lei   lei   lei   lei   lei   lei   lei   lei   le    lei   "
            + "lei   leng  leng  leng  li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    li    "
            + "li    li    li    li    li    li    lia   lian  lian  lian  lian  lian  lian  lian  lian  lian  lian  lian  lian  lian  lian  liang liang liang liang liang liang liang liang liang liang liang "
            + "liao  liao  liao  liao  liao  liao  liao  lao   le    liao  liao  liao  liao  lie   lie   lie   lie   lie   lin   lin   lin   lin   lin   lin   lin   lin   lin   lin   lin   lin   ling  ling  "
            + "ling  ling  ling  ling  ling  ling  ling  ling  ling  ling  ling  ling  liu   liu   liu   liu   liu   liu   liu   liu   liu   liu   liu   long  long  long  long  long  long  long  long  long  "
            + "lou   lou   lou   lou   lou   lou   lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    lu    "
            + "lu    lu    lu    lu    lu    lu    lu    lu    luan  luan  luan  luan  luan  luan  lue   lue   lun   lun   lun   lun   lun   lun   lun   luo   luo   luo   luo   luo   luo   luo   luo   luo   "
            + "luo   luo   luo   ma    ma    ma    ma    ma    ma    ma    ma    ma    mai   mai   mai   mai   mai   mai   man   man   man   man   man   man   man   man   man   mang  mang  mang  mang  mang  "
            + "mang  mao   mao   mao   mao   mao   mao   mao   mao   mao   mao   mao   mao   me    mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   mei   men   men   "
            + "men   meng  meng  meng  meng  meng  meng  meng  meng  mi    mi    mi    mi    mi    mi    mi    mi    mi    mi    mi    mi    mi    mi    mian  mian  mian  mian  mian  mian  mian  mian  mian  "
            + "miao  miao  miao  miao  miao  miao  miao  miao  mie   mie   min   min   min   min   min   min   ming  ming  ming  ming  ming  ming  miu   mo    mo    mo    mo    mo    mo    mo    mo    mo    "
            + "mo    mo    mo    mo    mo    mo    mo    mo    mou   mou   mou   mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    mu    na    na    na    na    na    na    "
            + "na    nai   nai   nai   nai   nai   nan   nan   nan   nang  nao   nao   nao   nao   nao   ne    nei   nei   nen   neng  ni    ni    ni    ni    ni    ni    ni    ni    ni    ni    ni    nian  "
            + "nian  nian  nian  nian  nian  nian  niang niang niao  niao  nie   nie   nie   nie   nie   nie   nie   nin   ning  ning  ning  ning  ning  ning  niu   niu   niu   niu   nong  nong  nong  nong  "
            + "nu    nu    nu    nu    nuan  nue   nue   nuo   nuo   nuo   nuo   o     ou    ou    ou    ou    ou    ou    ou    pa    pa    pa    pa    pa    pa    pai   pai   pai   pai   pai   pai   pan   "
            + "pan   pan   pan   pan   pan   pan   pan   pang  pang  pang  pang  pang  pao   pao   pao   pao   pao   pao   pao   pei   pei   pei   pei   pei   pei   pei   pei   pei   pen   pen   peng  peng  "
            + "peng  peng  peng  peng  peng  peng  peng  peng  peng  peng  peng  peng  pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pi    pian  pian  pian  "
            + "pian  piao  piao  piao  piao  pie   pie   pin   pin   pin   pin   pin   ping  ping  ping  ping  ping  ping  ping  ping  ping  po    po    po    po    po    po    po    po    pou   pu    pu    "
            + "pu    pu    pu    pu    pu    pu    pu    pu    pu    pu    pu    pu    pu    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    "
            + "qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qi    qia   qia   qia   qian  qian  qian  qian  qian  qian  qian  qian  qian  qian  qian  qian  "
            + "qian  qian  qian  qian  qian  qian  qian  qian  qian  qian  qiang qiang qiang qiang qiang qiang qiang qiang qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  qiao  "
            + "qiao  qie   jia   qie   qie   qie   qin   qin   qin   qin   qin   qin   qin   qin   qin   qin   qin   qing  qing  qing  qing  qing  qing  qing  qing  qing  qing  qing  qing  qing  qiong qiong "
            + "qiu   qiu   qiu   qiu   qiu   qiu   qiu   qiu   qu    qu    qu    qu    qu    qu    qu    qu    qu    qu    qu    qu    qu    quan  quan  quan  quan  quan  quan  quan  quan  quan  quan  quan  "
            + "que   que   que   que   que   que   que   que   qun   qun   ran   ran   ran   ran   rang  rang  rang  rang  rang  rao   rao   rao   re    re    ren   ren   ren   ren   ren   ren   ren   ren   "
            + "ren   ren   reng  reng  ri    rong  rong  rong  rong  rong  rong  rong  rong  rong  rong  rou   rou   rou   ru    ru    ru    ru    ru    ru    ru    ru    ru    ru    ruan  ruan  rui   rui   "
            + "rui   run   run   ruo   ruo   sa    sa    sa    sai   sai   sai   sai   san   san   san   san   sang  sang  sang  sao   sao   sao   sao   se    se    se    sen   seng  sha   sha   sha   sha   "
            + "sha   sha   sha   sha   sha   shai  shai  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shan  shang shang shang shang shang shang shang shang shao  "
            + "shao  shao  shao  shao  shao  shao  shao  shao  shao  shao  she   she   she   she   she   she   she   she   she   she   she   she   shen  shen  shen  shen  shen  shen  shen  shen  shen  shen  "
            + "shen  shen  shen  shen  shen  shen  sheng sheng sheng sheng sheng sheng sheng sheng sheng sheng sheng shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shen  shi   shi   "
            + "shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   shi   "
            + "shou  shou  shou  shou  shou  shou  shou  shou  shou  shou  shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   "
            + "shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shu   shua  shua  shuai shuai shuai shuai shuan shuan shuangshuangshuangshui  shui  shui  shui  shun  shun  shun  shun  shuo  shuo  "
            + "shuo  shuo  si    si    si    si    si    si    si    si    si    si    si    si    ci    shi   si    si    song  song  song  song  song  song  song  song  sou   sou   sou   sou   su    su    "
            + "su    su    su    su    su    su    su    su    su    su    suan  suan  suan  sui   sui   sui   sui   sui   sui   sui   sui   sui   sui   sui   sun   sun   sun   suo   suo   suo   suo   suo   "
            + "suo   suo   suo   ta    ta    ta    ta    ta    ta    ta    ta    ta    tai   tai   tai   tai   tai   tai   tai   tai   tai   tan   tan   tan   tan   tan   tan   tan   tan   tan   tan   tan   "
            + "tan   tan   tan   tan   tan   tan   tan   tang  tang  tang  tang  tang  tang  tang  tang  tang  tang  tang  tang  tang  tao   tao   tao   tao   tao   tao   tao   tao   tao   tao   tao   te    "
            + "teng  teng  teng  teng  ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    ti    tian  tian  tian  tian  tian  tian  tian  tian  tiao  tiao  tiao  tiao  tiao  "
            + "tie   tie   tie   ting  ting  ting  ting  ting  ting  ting  ting  ting  ting  tong  tong  tong  tong  tong  tong  tong  tong  tong  tong  tong  tong  tong  tou   tou   tou   tou   tu    tu    "
            + "tu    tu    tu    tu    tu    tu    tu    tu    tu    tuan  tuan  tui   tui   tui   tui   tui   tui   tun   tun   tun   tuo   tuo   tuo   tuo   tuo   tuo   tuo   tuo   tuo   tuo   tuo   wa    "
            + "wa    wa    wa    wa    wa    wa    wai   wai   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wan   wang  wang  wang  wang  wang  wang  wang  "
            + "wang  wang  wang  wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   wei   "
            + "wei   wei   wei   wei   wen   wen   wen   wen   wen   wen   wen   wen   wen   wen   weng  weng  weng  wo    wo    wo    wo    wo    wo    wo    wo    wo    wu    wu    wu    wu    wu    wu    "
            + "wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    wu    xi    xi    xi    xi    xi    xi    xi    xi    xi    "
            + "xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xi    xia   xia   xia   xia   xia   xia   "
            + "xia   xia   xia   xia   sha   xia   xia   xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  xian  "
            + "xian  xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiang xiao  xiao  xiao  xue   xiao  xiao  xiao  xiao  xiao  xiao  xiao  "
            + "xiao  xiao  xiao  xiao  xiao  xiao  xiao  xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xie   xin   xin   xin   xin   "
            + "xin   xin   xin   xin   xin   xin   xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xing  xiong xiong xiong xiong xiong xiong xiong xiu   xiu   xiu   xiu   "
            + "xiu   xiu   xiu   xiu   xiu   xu    xu    xu    xu    xu    xu    xu    xu    xu    xu    xu    xu    xu    chu   xu    xu    xu    xu    xu    xuan  xuan  xuan  xuan  xuan  xuan  xuan  xuan  "
            + "xuan  xuan  xue   xue   xue   xue   xue   xue   xun   xun   xun   xun   xun   xun   xun   xun   xun   xun   xun   xun   xun   xun   ya    ya    ya    ya    ya    ya    ya    ya    ya    ya    "
            + "ya    ya    ya    ya    ya    ya    yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   yan   "
            + "yan   yan   yan   yan   yan   yan   yan   yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yang  yao   yao   yao   yao   yao   yao   yao   yao   "
            + "yao   yao   yao   yao   yao   yao   yao   ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    ye    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    "
            + "yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    "
            + "yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yi    yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   yin   ying  ying  ying  ying  ying  "
            + "ying  ying  ying  ying  ying  ying  ying  ying  ying  ying  ying  ying  ying  yo    yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  yong  you   you   you   "
            + "you   you   you   you   you   you   you   you   you   you   you   you   you   you   you   you   you   yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    "
            + "yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    xu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yu    yuan  yuan  "
            + "yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yuan  yue   yue   yue   yue   yao   yue   yue   yue   yue   yue   yun   yun   yun   yun   "
            + "yun   yun   yun   yun   yun   yun   yun   yun   za    za    za    zai   zai   zai   zai   zai   zai   zai   zan   zan   zan   zan   zang  zang  zang  zao   zao   zao   zao   zao   zao   zao   "
            + "zao   zao   zao   zao   zao   zao   zao   ze    ze    ze    ze    zei   zen   zeng  zeng  ceng  zeng  zha   zha   zha   zha   ya    zha   zha   zha   zha   zha   za    zha   zha   zha   zhai  "
            + "zhai  zhai  zhai  zhai  zhai  zhan  zhan  zhan  zhan  zhan  zhan  zhan  nian  zhan  zhan  zhan  zhan  zhan  zhan  zhan  zhan  zhan  zhang zhang zhang zhang zhang zhang zhang zhang zhang zhang "
            + "zhang zhang zhang zhang zhang zhao  zhao  zhao  zhao  zhao  zhao  zhao  zhao  zhao  zhao  zhe   zhe   zhe   zhe   zhe   zhe   zhe   zhe   zhe   zhe   zhen  zhen  zhen  zhen  zhen  zhen  zhen  "
            + "zhen  zhen  zhen  zhen  zhen  zhen  zhen  zhen  zhen  zheng zheng zheng zheng zheng zheng zheng zheng zheng zheng zheng zhen  zheng zheng zheng zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   "
            + "zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   zhi   "
            + "zhi   zhi   zhi   zhong zhong zhong zhong zhong zhong zhong zhong zhong zhong zhong zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhou  zhu   zhu   zhu   zhu   "
            + "zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhu   zhua  zhao  zhuai zhuan zhuan zhuan zhuan zhuan zhuan zhuang"
            + "zhuangzhuangzhuangzhuangzhuangzhuangchui  zhui  zhui  zhui  zhui  zhui  zhun  zhun  zhuo  zhuo  zhuo  zhuo  zuo   zhuo  zhuo  zhuo  zhe   zhuo  zhuo  zi    zi    zi    zi    zi    zi    zi    "
            + "zi    zai   zi    zi    zi    zi    zi    zi    zong  zong  zong  zong  zong  zong  zong  zou   zou   zou   zou   zu    zu    zu    zu    zu    zu    zu    zu    zuan  zuan  zui   zui   zui   "
            + "zui   zun   zun   zuo   zuo   zuo   zha   zuo   zuo   zuo   zuo                                 chu   ji    wu    gai   nian  sa    pi    gen   cheng ge    nao   e     gun   yu    pie   bi    "
            + "tuo   yao   yao   zhi   di    xin   yin   kui   yu    gao   tao   zhu   ji    nai   mie   ji    qi    mi    bei   se    gu    ze    she   cuo   yan   jue   si    ye    yan   fang  po    gui   "
            + "kui   bian  ze    gua   you   dao   yi    wen   jing  ku    gui   kai   la    ji    shan  wan   kuai  piao  jue   qiao  huo   yi    jiong wang  ren   ding  zhang le    sa    ge    mu    ren   "
            + "yu    pi    ya    wa    wu    chang cang  kang  zhu   ning  ka    you   yi    gou   tong  tuo   ni    ga    ji    er    you   kua   kan   zhu   yi    tiao  chai  jiao  nong  mou   chou  yan   "
            + "li    qiu   li    yu    ping  yong  qi    feng  qian  ruo   pai   zhuo  shu   luo   wo    bi    ti    guan  kong  ju    fen   yan   xie   ji    wei   zong  lou   tang  bin   nuo   chi   xi    "
            + "jing  jian  jiao  jiu   tong  xuan  dan   tong  tun   she   qian  zu    yue   cuan  di    xi    xun   hong  guo   chan  kui   bao   pu    hong  fu    fu    su    si    tou   yan   bo    gun   "
            + "mao   xie   luan  pou   bing  ying  luo   lei   bing  hu    lie   xian  song  mi    zhong ming  yan   jie   hong  shan  ou    ju    ne    gu    he    di    zhao  qu    yi    kuang lei   gua   "
            + "ji    hui   shen  gou   quan  zheng hun   xu    qiao  gao   kuang ei    zou   zhuo  wei   yu    shen  chan  sui   chen  jian  xue   ye    e     yu    xuan  an    di    zi    pian  mo    dang  "
            + "su    shi   mi    zhe   jian  zen   qiao  jue   yan   zhan  chen  jie   jin   fu    wu    qian  jing  ban   dian  zuo   bei   xing  gai   zhi   nie   zou   chui  pi    wei   huang kui   xi    "
            + "han   qiong kuang mang  wu    fang  bing  pi    bei   ye    di    tai   jia   zhi   zhu   kuai  qie   huan  yun   li    ying  gao   xi    fu    pi    tan   yan   juan  yan   yin   zhang po    "
            + "shan  zou   ling  feng  chu   huan  mai   qu    shao  he    ge    meng  xu    xie   sou   xie   jue   yin   qian  dang  chang si    bian  ben   qiu   ben   e     fa    shu   ji    yong  he    "
            + "wei   wu    ge    zhen  kuang pi    yi    li    qi    ban   gan   long  dian  lu    che   chi   tuo   ni    mu    ao    ya    die   dong  kai   shan  shang nao   gai   yin   cheng shi   guo   "
            + "xun   lie   yuan  zhi   an    yi    pi    nian  peng  tu    sao   dai   ku    die   yin   leng  hou   ge    yuan  man   yong  liang chi   xin   pi    yi    cao   jiao  nai   du    qian  ji    "
            + "wan   qiong qi    xiang fu    yan   yun   fei   ji    li    e     ju    pi    zhi   rui   xian  chang cong  qin   wu    qian  qi    shan  bian  zhu   kou   yi    mo    gan   pie   long  ba    "
            + "mu    ju    ran   qing  chi   fu    ling  niao  yin   mao   ying  qiong min   shao  qian  ti    rao   bi    ci    ju    tong  hui   zhu   ting  qiao  fu    ren   xing  quan  hui   xun   ming  "
            + "ji    jiao  chong jiang luo   xing  xun   gen   jin   mai   sun   hong  zhou  kan   bi    shi   wo    you   e     mei   you   li    tu    xian  fu    sui   you   di    shen  guan  lang  ying  "
            + "chun  jing  qi    xi    song  jin   nai   qi    ba    shu   chang tie   yu    huan  bi    fu    tu    dan   cui   yan   ju    dang  jian  wan   ying  gu    han   qia   feng  ren   xiang wei   "
            + "chan  kai   qi    kui   xi    e     bao   pa    ting  lou   pai   xuan  jia   zhen  shi   ru    mo    en    bei   weng  hao   ji    li    bang  jian  shuo  lang  ying  yu    su    meng  dou   "
            + "xi    lian  cu    lin   qu    kou   xu    liao  hui   xun   jue   rui   zui   ji    meng  fan   qi    hong  xie   hong  wei   yi    weng  sou   bi    hao   tai   ru    xun   xian  gao   li    "
            + "huo   qu    heng  fan   nie   mi    gong  yi    kuang lian  da    yi    xi    zang  pao   you   liao  ga    gan   shou  men   tuan  chen  fu    pan   ao    jie   jiao  za    yi    lu    jun   "
            + "tian  ye    ai    na    ji    guai  bai   ju    pou   lie   qian  guan  die   zha   ya    qin   yu    an    xuan  bing  kui   yuan  shu   en    chuai jian  shuo  zhan  nuo   sang  luo   ying  "
            + "zhi   han   zhe   xie   lu    zun   cuan  gan   huan  pi    xing  zhuo  huo   zuan  nang  yi    te    dai   shi   bu    chi   ji    kou   dao   le    zha   ya    yao   fu    wu    yi    dai   "
            + "li    e     bi    bei   guo   qin   yin   za    ka    ga    gu    ling  dong  ning  duo   nao   you   si    kuang ji    shen  hui   da    lie   yi    xiao  bi    ci    guang hui   xiu   yi    "
            + "pai   kuai  duo   ji    mie   mi    zha   nong  gen   mou   ma    chi   lao   geng  wu    zha   suo   zao   xi    zuo   ji    feng  ze    nuo   miao  lin   zhuan zhao  tao   hu    cui   sha   "
            + "yo    dan   bo    ding  lang  li    shua  chuai die   da    nan   li    kui   jie   yong  kui   jiu   sou   yin   chi   jie   lou   ku    o     hui   qin   ao    su    du    ke    nie   he    "
            + "chen  suo   ge    a     n     hao   die   ai    ai    suo   hai   tong  chi   pei   lei   cao   piao  qi    ying  beng  sou   di    mi    peng  jue   liao  pu    chuai jiao  o     qin   lu    "
            + "ceng  deng  hao   jin   jue   yi    sai   pi    ru    ca    huo   nang  wei   jian  nan   lun   hu    ling  you   yu    qing  yu    huan  wei   zhi   pei   tang  chou  ze    guo   wei   wo    "
            + "man   zhang fu    fan   ji    qi    qian  qi    qu    ya    xian  ao    cen   lan   ba    hu    ke    dong  jia   xiu   dai   gou   mao   min   yi    dong  jiao  xun   zheng lao   lai   song  "
            + "yan   gu    xiao  guo   kong  jue   rong  yao   wai   zai   wei   yu    cuo   lou   zi    mei   sheng song  ji    zhang lin   deng  bin   yi    dian  chi   pang  cu    xun   yang  hou   lai   "
            + "xi    chang huang yao   zheng jiao  qu    shan  quan  qiu   an    guang ma    niu   yun   xia   pao   fei   rong  kuai  shou  sun   bi    juan  li    yu    xian  yin   suan  yi    guo   luo   "
            + "ni    she   cu    mi    hu    cha   wei   wei   mei   nao   zhang jing  jue   liao  xie   xun   huan  chuan huo   sun   yin   zhi   shi   tang  tun   xi    ren   yu    chi   yi    xiang bo    "
            + "yu    hun   cha   sou   mo    xiu   jin   san   zhuan nang  pi    wu    gui   pao   xiu   xiang tuo   an    yu    bi    geng  ao    jin   chan  xie   lin   ying  xin   dao   cun   chan  wu    "
            + "zhi   ou    chong wu    kai   chang chuangsong  bian  niu   hu    chu   peng  da    yang  zuo   ni    fu    chao  yi    yi    tong  yan   ce    kai   xun   ke    yun   bei   song  qian  kui   "
            + "kun   yi    ti    quan  qie   xing  fei   chang wang  chou  hu    cui   yun   kui   e     leng  zhui  qiao  bi    su    qian  yong  jing  qiao  chong chu   lin   meng  tian  hui   shuan yan   "
            + "wei   hong  min   kang  ta    lu    kun   jiu   lang  yu    chang xi    wen   hun   e     qu    que   he    tian  que   han   qiang pan   qiang shui  qi    si    cha   feng  yuan  mu    mian  "
            + "dun   mi    gu    bian  wen   hang  wei   le    gan   shu   long  lu    yang  si    tuo   ling  mao   luo   xuan  pan   tuo   hong  min   jing  huan  wei   lie   jia   zhen  yin   hui   zhu   "
            + "ji    xu    hui   tao   xun   jiang liu   hu    xun   ru    su    wu    lai   wei   zhuo  juan  cen   bang  xi    mei   huan  zhu   qi    xi    song  du    zhuo  pi    mian  gan   fei   cong  "
            + "shen  guan  lu    shuan xie   yan   mian  jiao  sou   huang xu    pen   jian  xuan  wo    mei   yan   qin   ke    she   mang  ying  pu    li    ru    ta    hun   bi    xiu   fu    tang  pang  "
            + "ming  huang ying  xiao  lan   cao   hu    luo   huan  lian  zhu   yi    lu    xuan  gan   shu   si    shan  shao  tong  chan  lai   sui   li    dan   chan  lian  ru    pu    bi    hao   zhuo  "
            + "han   xie   ying  yue   fen   hao   ba    mian  gui   dang  mi    you   chen  ning  qian  qian  wu    liao  qian  huan  jian  jian  chuo  ya    wu    jiong ze    yi    er    jia   jing  dai   "
            + "hou   pang  bu    li    qiu   xiao  ti    qun   kui   wei   huan  lu    chuan huang qiu   xia   ao    gou   ta    liu   xian  lin   ju    xie   miao  sui   la    ji    hui   tuan  zhi   kao   "
            + "zhi   ji    e     can   xi    ju    chan  jing  nu    mi    fu    bi    yu    che   shuo  fei   yan   wu    yu    bi    jin   zi    gui   niu   yu    si    da    zhou  shan  qie   ya    rao   "
            + "shu   luan  jiao  pin   cha   li    ping  wa    xian  suo   di    wei   e     jing  biao  jie   chang bi    chan  nu    ao    yuan  ting  wu    gou   mo    pi    ai    pin   chi   li    yan   "
            + "qiang piao  chang lei   zhang xi    shan  bi    niao  ma    shuangga    ga    fu    nu    zi    jie   jue   bao   zang  si    fu    zou   yi    nu    dai   xiao  hua   pian  li    qi    ke    "
            + "zhui  can   zhi   wu    ao    liu   shan  biao  cong  chan  ji    xiang si    yu    zhou  ge    wan   kuang yun   pi    shu   gan   xie   fu    zhou  fu    chu   dai   ku    hang  jiang geng  "
            + "xiao  ti    ling  qi    fei   shang gun   duo   shou  liu   quan  wan   zi    ke    xiang ti    miao  hui   si    bian  gou   zhui  min   jin   zhen  ru    gao   li    yi    jian  bin   piao  "
            + "man   lei   mou   sao   xie   liao  zeng  jiang qian  qiao  huan  zuan  yao   ji    chuan zai   yong  ding  ji    wei   bin   wen   jue   ke    long  dian  dai   po    min   jia   er    gong  "
            + "xu    ya    hang  yao   luo   xi    hui   lian  qi    ying  qi    hu    kun   yan   cong  wan   chen  ju    mao   yu    yuan  xia   nao   ai    tang  jin   huang ying  cui   cong  xuan  zhang "
            + "pu    can   qu    lu    bi    zan   wen   wei   yun   tao   wu    biao  qi    cha   ma    li    pi    miao  yao   rui   jian  chu   cheng cong  xiao  fang  pa    zhu   nai   zhi   zhe   long  "
            + "jiu   ping  lu    xia   xiao  you   zhi   tuo   zhi   ling  gou   di    li    duo   cheng kao   lao   ya    rao   zhi   zhen  guang qi    ting  gua   jiu   hua   heng  gui   jie   luan  juan  "
            + "an    xu    fan   gu    fu    jue   zi    suo   ling  chu   fen   du    qian  zhao  luo   chui  liang guo   jian  di    ju    zou   shen  nan   zha   lian  lan   ji    pin   ju    qiu   duan  "
            + "chui  chen  lu    cha   ju    xuan  mei   ying  zhen  fei   ta    sun   xie   gao   cui   gao   shuo  bin   rong  zhu   xie   jin   qiang qi    chu   tang  zhu   hu    gan   yue   qing  tuo   "
            + "jue   qiao  qin   lu    zun   xi    ju    yuan  lei   yan   lin   bo    cha   you   ao    mo    cu    shang tian  yun   lian  piao  dan   ji    bin   yi    ren   e     gu    ke    lu    zhi   "
            + "yi    zhen  hu    li    yao   shi   zhi   quan  lu    zhe   nian  wang  chuo  zi    cou   lu    lin   wei   jian  qiang jia   ji    ji    kan   deng  gai   jian  zang  ou    ling  bu    beng  "
            + "zeng  pi    pu    ga    la    gan   hao   tan   gao   ze    xin   yun   jiong he    zan   mao   yu    chang ni    qi    cheng ye    chao  yan   hui   bu    han   gui   xuan  kui   ai    ming  "
            + "tun   xun   yao   xi    nang  ben   shi   kuang yi    zhi   zi    gai   jin   zhen  lai   qiu   ji    dan   fu    chan  ji    xi    di    yu    gou   jin   qu    jian  jiang pin   mao   gu    "
            + "wu    gu    ji    ju    jian  pian  kao   qie   sa    bai   ge    bai   mao   mu    cui   jian  san   shu   chang lu    pu    qu    pie   dao   xian  chuan dong  ya    yin   ke    yun   pu    "
            + "chi   jiao  du    die   you   yuan  guo   yue   wo    rong  huang jing  ruan  tai   gong  zhun  na    yao   qian  long  dong  ka    lu    jia   shen  zhou  zuo   gua   zhen  qu    zhi   jing  "
            + "guang dong  yan   kuai  sa    hai   pian  zhen  mi    tun   luo   cuo   pao   wan   niao  jing  yan   fei   yu    zong  ding  jian  cou   nan   mian  wa    e     shu   cheng ying  ge    lu    "
            + "bin   teng  zhi   chuai gu    meng  sao   shan  lian  lin   yu    xi    yi    sha   xin   she   biao  sa    ju    sou   biao  biao  shu   gou   gu    hu    fei   ji    lan   yu    pei   mao   "
            + "zhan  jing  ni    liu   yi    yang  wei   dun   qiang shi   hu    zhu   xuan  tai   ye    yang  wu    han   men   chao  yan   hu    yu    wei   duan  bao   xuan  bian  tui   liu   man   shang "
            + "yun   yi    yu    fan   sui   xian  jue   cuan  biao  dao   xu    xi    li    hu    jiong hu    fei   shi   si    xian  zhi   qu    hu    fu    zuo   mi    zhi   ci    zhen  tiao  qi    chan  "
            + "xi    zhuo  xi    rang  te    tan   dui   jia   hui   nu    nen   yang  zi    que   qian  min   te    qi    dui   mao   men   gang  yu    yu    da    xue   miao  ji    gan   dang  huo   che   "
            + "dun   ya    zhuo  bian  feng  fa    ai    li    long  zha   tong  di    la    tuo   fu    xing  mang  xia   qiao  zhai  dong  nao   ge    wo    qi    dui   bei   ding  chen  du    jie   di    "
            + "xuan  bian  zhe   gun   sang  qing  qu    dun   deng  jiang ca    meng  bo    kan   zhi   fu    fu    xu    mian  kou   dun   miao  dan   sheng yuan  yi    sui   zi    chi   mou   lai   jian  "
            + "di    suo   ya    ni    sui   pi    rui   sou   kui   mao   ke    ming  piao  cheng kan   lin   gu    ting  bi    quan  tian  fan   zhen  she   wan   tuan  fu    gang  gu    li    yan   pi    "
            + "lan   li    ji    zeng  he    guan  juan  jin   ga    yi    po    zhao  liao  tu    chuan shan  men   chai  nu    bu    tai   ju    ban   qian  fang  kang  tou   huo   ba    yu    zheng gu    "
            + "ke    po    bu    bo    yue   mu    tan   dian  shuo  shi   xuan  ta    bi    ni    pi    duo   kao   lao   er    you   cheng jia   nao   ye    dang  diao  yin   kai   zhu   ding  diu   hua   "
            + "quan  ha    sha   diao  zheng se    chong tang  an    ru    lao   lai   te    keng  zeng  li    gao   e     cuo   lue   liu   kai   jian  lang  qin   ju    a     qiang nuo   ben   de    ke    "
            + "kun   gu    huo   pei   juan  tan   zi    qie   kai   si    e     cha   sou   huan  ai    lou   qiang fei   mei   mo    ge    juan  na    liu   yi    jia   bin   biao  tang  man   luo   yong  "
            + "zu    xuan  di    chan  jue   pu    lu    dui   lan   pu    cuan  qiang deng  huo   zhuo  yi    cha   biao  zhong shen  cuo   zhi   bi    zi    mo    shu   lu    ji    fu    lang  ke    ren   "
            + "zhen  ji    se    nian  fu    rang  gui   jiao  hao   xi    po    die   hu    yong  jiu   yuan  bao   zhen  gu    dong  lu    qu    chi   si    er    zhi   gua   xiu   luan  bo    li    gu    "
            + "yu    xian  ti    wu    miao  an    bei   chun  hu    e     ci    mei   wu    yao   jian  ying  zhe   liu   liao  jiao  jiu   yu    hu    lu    guan  ne    ding  jie   li    shan  li    you   "
            + "gan   ke    dan   zha   pao   zhu   xuan  jia   ya    yi    zhi   lao   wu    cuo   xian  sha   zhu   fei   gu    wei   yu    yu    dan   la    yi    hou   chai  lou   jia   sao   chi   mo    "
            + "ban   ji    huang biao  luo   ying  zhai  long  yin   chou  ban   lai   yi    dian  pi    dian  qu    yi    song  xi    qiong zhun  bian  yao   tiao  dou   ke    yu    xun   ju    yu    yi    "
            + "cha   na    ren   jin   mei   pan   dang  jia   ge    ken   lian  cheng lian  jian  biao  chu   ti    bi    ju    duo   da    bei   bao   lu    bian  lan   chi   zhe   qiang ru    pan   pi    "
            + "xu    jun   cun   jin   lei   zi    chao  si    huo   lao   tang  ou    lou   jiang nou   mo    die   ding  dan   ling  ning  gua   kui   ao    tan   han   qi    hang  jie   he    ying  ke    "
            + "han   e     zhuan nie   man   sang  hao   ru    pin   hu    qian  qiu   ji    chai  hui   ge    meng  fu    pi    rui   xian  hao   jie   gong  dou   yin   chi   han   gu    he    li    you   "
            + "ran   zha   qiu   ling  cheng you   qiong jia   nao   zhi   si    qu    ting  kuo   qi    jiao  yang  mou   shen  zhe   shao  wu    li    chu   fu    qiang qing  qi    xi    yu    fei   guo   "
            + "guo   yi    pi    tiao  quan  wan   lang  meng  chun  rong  nan   fu    kui   ke    fu    sou   yu    you   lou   qiu   bian  mao   qin   ao    man   mang  ma    yuan  xi    chi   tang  pang  "
            + "shi   huang cao   piao  tang  xi    xiang zhong zhang shuai mao   peng  hui   pan   shan  huo   meng  chan  lian  mie   li    du    qu    fou   ying  qing  xia   shi   zhu   yu    ji    du    "
            + "ji    jian  zhao  zi    hu    qiong po    da    sheng ze    gou   li    si    tiao  jia   bian  chi   kou   bi    xian  yan   quan  zheng yun   shi   gang  pa    shao  xiao  qing  ze    qie   "
            + "zhu   ruo   qian  tuo   bi    dan   kong  yuan  xiao  zhen  kui   huang hou   gou   fei   li    bi    chi   su    mie   dou   lu    duan  gui   dian  zan   deng  bo    lai   zhou  yu    yu    "
            + "chong xi    nie   nu    chuan shan  yi    bi    zhong ban   fang  ge    lu    zhu   ze    xi    shao  wei   meng  shou  cao   chong meng  qin   niao  jia   qiu   sha   bi    di    qiang suo   "
            + "jie   tang  xi    xian  mi    ba    li    tiao  xi    zi    can   lin   zong  san   hou   zan   ci    xu    rou   qiu   jiang gen   ji    yi    ling  xi    zhu   fei   jian  pian  he    yi    "
            + "mi    zhi   qi    qi    yao   dao   fu    qu    jiu   ju    lie   zi    zan   nan   zhe   jiang shi   ding  gan   zhou  yi    gu    cu    tuo   xian  ming  zhi   yan   shai  cheng tu    lei   "
            + "kun   pei   hu    ti    xu    hai   tang  lao   bu    jiao  xi    ju    li    xun   shi   cuo   dun   qiong xue   cu    bie   bao   ta    jian  fu    qiang zhi   fu    shan  li    tuo   jia   "
            + "bo    tai   kui   qiao  bi    xian  xian  ji    jiao  liang ji    chuo  huai  chi   zhi   dian  bo    zhi   jian  die   chuai zhong ju    duo   cuo   pian  rou   nie   pan   qi    chu   jue   "
            + "pu    fan   cu    zhu   lin   chan  lie   zuan  xie   zhi   diao  mo    xiu   mo    pi    hu    jue   shang gu    zi    gong  su    zhi   zi    qing  jing  yu    li    wen   ting  ji    pei   "
            + "fei   sha   yin   ai    xian  mai   chen  ju    bao   tiao  zi    ken   yu    chuo  wo    min   yuan  tuo   zhui  sun   juan  ju    luo   qu    chou  qiong luan  wu    zan   mou   ao    liu   "
            + "bei   xin   you   fang  ba    ping  nian  lu    su    fu    hou   tai   gui   jie   wei   er    ji    jiao  xiang xun   geng  li    lian  jian  shi   tiao  gun   sha   huan  ji    qing  ling  "
            + "zou   fei   kun   chang gu    ni    nian  diao  shi   zi    fen   die   e     qiu   fu    huang bian  sao   ao    qi    ta    guan  yao   le    biao  xue   man   min   yong  gui   shan  zun   "
            + "li    da    yang  da    qiao  man   jian  ju    rou   gou   bei   jie   tou   ku    gu    di    hou   ge    ke    bi    lou   qia   kuan  bin   du    mei   ba    yan   liang xiao  wang  chi   "
            + "xiang yan   tie   tao   yong  biao  kun   mao   ran   tiao  ji    zi    xiu   quan  jiu   bin   huan  lie   mo    hui   mi    ji    jun   zhu   mi    qi    ao    she   lin   dai   chu   you   "
            + "xia   yi    qu    du    li    qing  can   an    fen   you   wu    yan   xi    qiu   han   zha   ";

    private PinyinFull() {
    }

    /** 单字全拼；非 GB2312 汉字返回空串 */
    public static String of(char c) {
        try {
            byte[] bytes = String.valueOf(c).getBytes("GBK");
            if (bytes.length != 2) {
                return "";
            }
            int hi = bytes[0] & 0xFF;
            int lo = bytes[1] & 0xFF;
            if (hi < FIRST_HIGH || hi >= FIRST_HIGH + ROWS || lo < FIRST_LOW
                    || lo >= FIRST_LOW + COLS) {
                return "";
            }
            int slot = (hi - FIRST_HIGH) * COLS + (lo - FIRST_LOW);
            int at = slot * WIDTH;
            return TABLE.substring(at, at + WIDTH).trim();
        } catch (Exception e) {
            return "";
        }
    }

    /** 整串全拼：汉字取拼音，字母数字与扩展名点号原样小写保留，其余字符丢弃 */
    public static String of(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length() * 2);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String py = of(c);
            if (!py.isEmpty()) {
                sb.append(py);
            } else if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.') {
                sb.append(c);
            } else if (c >= 'A' && c <= 'Z') {
                sb.append((char) (c + 32));
            }
        }
        return sb.toString();
    }
}
