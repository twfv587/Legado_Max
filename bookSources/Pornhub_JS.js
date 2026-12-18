var config = {
  "bookSourceUrl": "https://cn.pornhub365.com/",
  "bookSourceName": "Pornhub（JS独立版）",
  "bookSourceType": 4,
  "bookSourceGroup": "视频·JavaScript",
  "bookSourceComment": "参考原版功能独立迁移；原版文件不修改。线路由 X99 发布页动态获取；支持全线路测速与手动切换，测速不自动切换线路。请求失败在当前线路重试一次；发现和目录空解析最多重试两次。页面诊断识别验证页和常见错误页，避免无效重试。演员简介按钮与虚拟书籍流程保留。演员主页头像提取按旧版规则。列表封面 phImage() 完全恢复旧版实现，不额外过滤视频扩展名。详情封面单独封装为 phLegacyDetailCover()，逐项沿用旧版 ruleBookInfo.coverUrl：频道页调用 phChannelCover；普通页优先 og:image、twitter:image；类别页按旧版条件回退首个视频卡片封面及首张图片；不继承列表封面。；发现入口按旧版最大化移植：补齐首页、推荐、视频排序、频道排序、全部17种语言及演员高级筛选各条件快捷入口；类别页由JS发现解析器分层解析主类别和子类别。旧版动态文本框/下拉组合筛选与搜索词收藏管理不属于JS独立书源静态发现入口接口，关键词仍走App原生搜索。",
  "header": "{\"User-Agent\":\"Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36\",\"Referer\":\"https://cn.pornhub365.com/\"}",
  "concurrentRate": "1/800",
  "enabledCookieJar": true,
  "jsLib": "\n/* =====================================================\n * Pornhub 动态线路核心\n * 线路来源：phLines / ph_lines\n * 当前线路：ph_base\n * 不使用任何固定旧线路\n * ===================================================== */\n\n/* 安全读取持久化变量 */\nfunction PH_getStore(key){\n    var v = '';\n    /* source变量优先，避免java侧旧值覆盖用户刚选的线路 */\n    try{\n        if(typeof source !== 'undefined' && source && typeof source.get === 'function'){\n            v = source.get(key);\n        }\n    }catch(e){}\n    if(v === null || typeof v === 'undefined' || String(v) === ''){\n        try{\n            if(typeof java !== 'undefined' && java && typeof java.get === 'function'){\n                v = java.get(key);\n            }\n        }catch(e){}\n    }\n    return v;\n}\n\n/* 解析动态线路池 */\nfunction PH_dynamicLines(){\n    var raw=PH_getStore('ph_lines'),arr=[];\n    try{arr=JSON.parse(String(raw||'[]'))||[];}catch(e){arr=[];}\n    if(Object.prototype.toString.call(arr)!=='[object Array]')return [];\n    var out=[],seen={};\n    for(var i=0;i<arr.length;i++){\n        var u=String(arr[i]||'').trim();\n        if(!u)continue;\n        if(!/^https?:\\/\\//i.test(u))u='https://'+u;\n        var m=u.match(/^(https?:\\/\\/[^\\/?#]+)/i);\n        if(!m)continue;\n        u=m[1].replace(/\\/+$/,'');\n        var k=u.toLowerCase();\n        if(!seen[k]){seen[k]=1;out.push(u);}\n    }\n    return out;\n}\n\n/* 统一当前线路 */\nfunction phBase(){var b='';try{b=String(PH_getStore('ph_base')||'').trim();}catch(e){}if(!b)b='https://cn.pornhub365.com/';if(!/^https?:\\/\\//i.test(b))b='https://'+b;var m=b.match(/^(https?:\\/\\/[^\\/?#]+)/i);return m?m[1].replace(/\\/+$/,''):'';}\n\n/* 判断域名是否属于动态线路池 */\nfunction PH_isDynamicHost(host){\n    host=String(host||'').toLowerCase().replace(/:\\d+$/,'');\n    var roots=[phBase(),'https://cn.pornhub365.com/'].concat(PH_dynamicLines());\n    for(var i=0;i<roots.length;i++){\n        var m=String(roots[i]||'').match(/^https?:\\/\\/([^\\/?#]+)/i);\n        if(m&&m[1].toLowerCase().replace(/:\\d+$/,'')===host)return true;\n    }\n    return false;\n}\n\n/* URL 修正：仅映射动态线路池内的域名 */\nfunction phAbsUrl(u){\n    u = String(u || '').trim();\n    if(!u) return '';\n\n    var root = phBase();\n\n    if(/^https?:\\/\\//i.test(u)){\n        var m = u.match(/^(https?:\\/\\/)([^\\/?#]+)([\\s\\S]*)$/i);\n        if(!m) return u;\n\n        var host = String(m[2]).toLowerCase().replace(/:\\d+$/,'');\n\n        if(PH_isDynamicHost(host) && root){\n            return root + (m[3] || '');\n        }\n\n        /* 外部 CDN、图片和其他外链保持原样 */\n        return u;\n    }\n\n    if(/^\\/\\//.test(u)){\n        return 'https:' + u;\n    }\n\n    if(!root) return u;\n\n    if(u.charAt(0) !== '/') u = '/' + u;\n    return root + u;\n}\n\n/* Cloudflare / 访问验证页识别 */\n\n/* =====================================================\n * Pornhub 页面验证分类\n * 访问确认页与 Cloudflare 挑战页分开识别\n * ===================================================== */\n\n/* 识别 Pornhub 自身的访问确认页 */\nfunction PH_isEnterPage(html){\n    var s=String(html||'');\n\n    if(!s)return false;\n\n    return (\n        /请点击.{0,12}继续.{0,12}访问/i.test(s) ||\n        /Please click.{0,30}Continue/i.test(s) ||\n        /bookmark the site or visit.{0,30}\\/enter/i.test(s) ||\n        /[\"']\\/enter[\"']/i.test(s) ||\n        /继续访问[\\s\\S]{0,300}Continue/i.test(s)\n    );\n}\n\n/* Pornhub KEY 验证页：需要浏览器执行 JavaScript 设置会话 Cookie */\nfunction PH_isKeyChallenge(html){\n    var s=String(html||'');\n    if(!s)return false;\n    return (\n        /leastFactor\\s*\\(/i.test(s) ||\n        /document\\.cookie\\s*=\\s*[\"']KEY=/i.test(s) ||\n        /(?:^|[;\\s])KEY=|KEY\\s*\\+/i.test(s) && /Loading\\.\\.\\.|document\\.location\\.reload/i.test(s)\n    );\n}\n\n/* 只识别 Cloudflare 挑战页面 */\nfunction PH_isCloudflare(html){\n    var s=String(html||'');\n\n    if(!s)return false;\n\n    return (\n        /leastFactor\\s*\\(/i.test(s) ||\n        /document\\.cookie\\s*=\\s*[\"']KEY=/i.test(s) ||\n        /document\\.location\\.reload/i.test(s) ||\n        /onload\\s*=\\s*[\"']go\\(\\)/i.test(s) ||\n        /cf-chl-|challenge-platform/i.test(s) ||\n        /Just a moment/i.test(s) ||\n        /Checking your browser/i.test(s) ||\n        /Enable JavaScript and cookies/i.test(s)\n    );\n}\n\n/* 统一返回验证类型，便于日志和用户提示 */\nfunction PH_challengeType(html){\n    var s=String(html||'');\n    if(!s)return 'empty';\n    if(PH_isKeyChallenge(s))return 'KEY';\n    if(PH_isCloudflare(s))return 'Cloudflare';\n    if(/x-index-auth/i.test(s))return '站内访问验证';\n    if(PH_isEnterPage(s))return '站内继续访问页';\n    return '';\n}\n\n/* 兼容原有代码调用 */\nfunction PH_isChallenge(html){\n    var s=String(html||'');\n    if(!s)return true;\n    var type=PH_challengeType(s);\n    return !!type && type !== '站内继续访问页';\n}\n\nfunction phDecode(s){\n    return String(s||'')\n        .replace(/&nbsp;|&#160;/gi,' ')\n        .replace(/&amp;/gi,'&')\n        .replace(/&quot;/gi,'\"')\n        .replace(/&#39;|&apos;/gi,\"'\")\n        .replace(/&lt;/gi,String.fromCharCode(60))\n        .replace(/&gt;/gi,String.fromCharCode(62))\n        .replace(/&#(\\d+);/g,function(a,n){\n            return String.fromCharCode(parseInt(n,10));\n        })\n        .replace(/&#x([0-9a-f]+);/gi,function(a,n){\n            return String.fromCharCode(parseInt(n,16));\n        });\n}\n\nfunction phText(s){\n    return phDecode(\n        String(s||'')\n        .replace(/<script\\b[^>]*>[\\s\\S]*?<\\/script>/gi,'')\n        .replace(/<style\\b[^>]*>[\\s\\S]*?<\\/style>/gi,'')\n        .replace(/<!--[\\s\\S]*?-->/g,'')\n        .replace(/<br\\s*\\/?>/gi,' ')\n        .replace(/<[^>]*>/g,' ')\n    ).replace(/[\\r\\n\\t]+/g,' ').replace(/\\s+/g,' ').trim();\n}\n\nfunction phEsc(s){\n    return String(s==null?'':s)\n        .replace(/&/g,'&amp;')\n        .replace(/\"/g,'&quot;')\n        .replace(/</g,'&lt;')\n        .replace(/>/g,'&gt;')\n        .replace(/'/g,'&#39;');\n}\n\nfunction phAttr(tag,key){\n    var re=new RegExp(\n        '(?:^|\\\\s)'+key+'\\\\s*=\\\\s*(?:\"([^\"]*)\"|\\'([^\\']*)\\'|([^\\\\s>]+))',\n        'i'\n    );\n    var m=String(tag||'').match(re);\n    return m?phDecode(m[1]||m[2]||m[3]||''):'';\n}\n\nfunction phHasClass(tag,cls){\n    var c=phAttr(tag,'class');\n    return new RegExp('(^|\\\\s)'+cls+'(\\\\s|$)','i').test(c);\n}\n\nfunction phBlocks(html,tag,cls){\n    html=String(html||'');\n    var out=[];\n    var re=new RegExp('<'+tag+'\\\\b[^>]*>','ig');\n    var m;\n\n    while((m=re.exec(html))!==null){\n        if(!phHasClass(m[0],cls))continue;\n\n        var start=m.index;\n        var token=new RegExp('<\\\\/?'+tag+'\\\\b[^>]*>','ig');\n        token.lastIndex=re.lastIndex;\n\n        var depth=1,x,end=-1;\n\n        while((x=token.exec(html))!==null){\n            if(/^<\\//.test(x[0]))depth--;\n            else if(!/\\/>$/.test(x[0]))depth++;\n\n            if(depth===0){\n                end=token.lastIndex;\n                break;\n            }\n        }\n\n        if(end>start){\n            out.push(html.substring(start,end));\n            re.lastIndex=end;\n        }\n    }\n\n    return out;\n}\n\nfunction phAnchor(block,pattern){\n    var re=/<a\\b[^>]*>/ig,m;\n\n    while((m=re.exec(String(block||'')))!==null){\n        var h=phAttr(m[0],'href');\n\n        if(h&&(!pattern||pattern.test(h))){\n            return {\n                tag:m[0],\n                href:h,\n                title:phAttr(m[0],'title'),\n                pos:m.index\n            };\n        }\n    }\n\n    return null;\n}\n\n/* ==========================================================\n   图片封面提取\n   ========================================================== */\n\nfunction phImage(block){\n    var h=String(block||'');\n    var imgs=[];\n    var re=/<img\\b[^>]*>/ig;\n    var m;\n\n    while((m=re.exec(h))!==null){\n        imgs.push(m[0]);\n    }\n\n    function validImage(url){\n        url=String(url||'').trim();\n\n        if(!url)return false;\n        if(/^data:image\\//i.test(url))return false;\n        if(/^javascript:/i.test(url))return false;\n        if(/^about:/i.test(url))return false;\n        if(/^blob:/i.test(url))return false;\n\n        return true;\n    }\n\n    function getImage(tag,keys){\n        for(var k=0;k<keys.length;k++){\n            var value=phAttr(tag,keys[k]);\n\n            if(validImage(value)){\n                return phAbsUrl(value);\n            }\n        }\n\n        return '';\n    }\n\n    var videoThumb=null;\n    var pornstarThumb=null;\n    var firstImg=null;\n\n    for(var i=0;i<imgs.length;i++){\n        var tag=imgs[i];\n\n        if(!firstImg)firstImg=tag;\n\n        if(!videoThumb&&phHasClass(tag,'videoThumb')){\n            videoThumb=tag;\n        }\n\n        if(!pornstarThumb&&phHasClass(tag,'pornstarThumb')){\n            pornstarThumb=tag;\n        }\n    }\n\n    if(videoThumb){\n        var videoCover=getImage(videoThumb,[\n            'src',\n            'data-path',\n            'data-src',\n            'data-lazy-src',\n            'data-original',\n            'data-mediumthumb',\n            'data-thumb_url',\n            'data-thumb_url_small',\n            'data-thumb'\n        ]);\n\n        if(videoCover)return videoCover;\n    }\n\n    var linkRe=/<a\\b[^>]*>/ig;\n    var linkMatch;\n\n    while((linkMatch=linkRe.exec(h))!==null){\n        var linkTag=linkMatch[0];\n\n        if(!phHasClass(linkTag,'imageLink'))continue;\n\n        var poster=phAttr(linkTag,'data-poster');\n\n        if(validImage(poster)){\n            return phAbsUrl(poster);\n        }\n\n        poster=phAttr(linkTag,'data-src');\n\n        if(validImage(poster)){\n            return phAbsUrl(poster);\n        }\n    }\n\n    if(pornstarThumb){\n        var pornstarCover=getImage(pornstarThumb,[\n            'data-thumb_url',\n            'data-src',\n            'src',\n            'data-path',\n            'data-original',\n            'data-lazy-src'\n        ]);\n\n        if(pornstarCover)return pornstarCover;\n    }\n\n    if(firstImg){\n        var oldCover=getImage(firstImg,[\n            'data-mediumthumb',\n            'data-thumb_url',\n            'data-thumb_url_small',\n            'data-path',\n            'data-lazy-src',\n            'data-original',\n            'data-src',\n            'data-thumb',\n            'src'\n        ]);\n\n        if(oldCover)return oldCover;\n    }\n\n    return '';\n}\n\nfunction phClassHtml(block,cls){\n    var re=/<([a-z0-9]+)\\b[^>]*>/ig,m;\n\n    while((m=re.exec(String(block||'')))!==null){\n        if(!phHasClass(m[0],cls))continue;\n\n        var tag=m[1];\n        var start=m.index;\n        var tok=new RegExp('<\\\\/?'+tag+'\\\\b[^>]*>','ig');\n        tok.lastIndex=re.lastIndex;\n\n        var d=1,x;\n\n        while((x=tok.exec(block))!==null){\n            if(/^<\\//.test(x[0]))d--;\n            else if(!/\\/>$/.test(x[0]))d++;\n\n            if(d===0){\n                return block.substring(start,tok.lastIndex);\n            }\n        }\n    }\n\n    return '';\n}\n\nfunction phClassText(block,cls){\n    return phText(phClassHtml(block,cls));\n}\n\nfunction phFirstClassText(block,cls){\n    var x=phClassHtml(block,cls);\n    return x?phText(x):'';\n}\n\n/* ==========================================================\n   新版视频列表\n   ========================================================== */\n\nfunction phMobileVideoItems(html){\n    html=String(html||'');\n\n    var blocks=phBlocks(html,'div','videoWrapper');\n    var out=[],seen={};\n\n    var diag={\n        wrapper:blocks.length,\n        hasJs:0,\n        hasVideoLink:0,\n        titleOk:0,\n        noTitle:0,\n        duplicate:0,\n        output:0\n    };\n\n    for(var i=0;i<blocks.length;i++){\n        var b=blocks[i];\n\n        if(!/js-video-element/i.test(b))continue;\n        diag.hasJs++;\n\n        var a=phAnchor(b,/view_video\\.php\\?viewkey=/i);\n        if(!a)continue;\n        diag.hasVideoLink++;\n\n        var url=phAbsUrl(a.href);\n        if(!url)continue;\n\n        if(seen[url]){\n            diag.duplicate++;\n            continue;\n        }\n\n        var title='';\n        var titleAnchor=/<a\\b[^>]*class=[\"'][^\"']*thumbnailTitle[^\"']*[\"'][^>]*>[\\s\\S]*?<\\/a>/i.exec(b);\n\n        if(titleAnchor)title=phText(titleAnchor[0]);\n        if(!title)title=phFirstClassText(b,'vidTitleWrapper');\n        if(!title)title=phFirstClassText(b,'title');\n        if(!title)title=a.title;\n\n        if(!title){\n            var im=b.match(/<img\\b[^>]*>/i);\n            if(im)title=phAttr(im[0],'alt');\n        }\n\n        title=phText(title);\n        if(!title){\n            diag.noTitle++;\n            continue;\n        }\n        diag.titleOk++;\n\n        seen[url]=1;\n\n        var duration=phClassText(b,'time');\n        if(!duration)duration=phClassText(b,'duration');\n\n        var views=phClassText(b,'videoViews');\n        if(!views)views=phClassText(b,'views');\n\n        var author=phClassText(b,'uploaderLink');\n        if(!author)author=phClassText(b,'performerNameInfo');\n\n        var intro=[author,duration,views]\n            .filter(function(x){return !!x;})\n            .join(' · ');\n\n        var cover=phImage(b);\n        if(!cover){\n            try{java.log('[PH封面] 新版视频卡片没有提取到封面：'+url);}catch(logError){}\n        }\n\n        out.push({\n            name:title,\n            url:url,\n            cover:cover,\n            intro:intro\n        });\n    }\n\n    diag.output=out.length;\n    try{java.log('[PH JS视频解析] videoWrapper='+diag.wrapper+\n        '；含js-video-element='+diag.hasJs+\n        '；找到详情链接='+diag.hasVideoLink+\n        '；标题提取成功='+diag.titleOk+\n        '；标题为空='+diag.noTitle+\n        '；重复链接='+diag.duplicate+\n        '；最终输出='+diag.output);}catch(logError){}\n\n    return out;\n}\n\nfunction phVideoItems(html){\n    html=String(html||'');\n\n    var all=phMobileVideoItems(html);\n    var out=[],seen={};\n\n    for(var i=0;i<all.length;i++){\n        var x=all[i];\n\n        if(!x.url||seen[x.url])continue;\n\n        seen[x.url]=1;\n        out.push(x);\n    }\n\n    return out;\n}\n\n/* ==========================================================\n   新版演员列表\n   ========================================================== */\n\nfunction phMobileModelItems(html){\n    var blocks=phBlocks(html,'div','pornstarWrap');\n    var out=[],seen={};\n\n    for(var i=0;i<blocks.length;i++){\n        var b=blocks[i];\n\n        if(!/performerCard/i.test(b))continue;\n\n        var a=phAnchor(b,/\\/(?:model|pornstar)\\//i);\n        if(!a)continue;\n\n        var url=phAbsUrl(a.href);\n        if(!url||seen[url])continue;\n\n        var name=phClassText(b,'performerNameInfo');\n\n        if(!name)name=phClassText(b,'performerCardName');\n        if(!name)name=phText(a.title);\n\n        name=phText(name);\n        if(!name)continue;\n\n        var img='';\n        var im=b.match(/<img\\b[^>]*class=[\"'][^\"']*pornstarThumb[^\"']*[\"'][^>]*>/i);\n\n        if(im){\n            img=phAttr(im[0],'data-thumb_url')||\n                phAttr(im[0],'data-src')||\n                phAttr(im[0],'src');\n        }\n\n        if(!img)img=phImage(b);\n\n        var intro=phClassText(b,'performerVideosViewsCount');\n\n        seen[url]=1;\n\n        out.push({\n            name:name,\n            url:url,\n            cover:phAbsUrl(img),\n            intro:intro\n        });\n    }\n\n    return out;\n}\n\n/* ==========================================================\n   旧版演员列表\n   ========================================================== */\n\nfunction phOldModelItems(html){\n    var blocks=phBlocks(html,'div','wrap');\n    var out=[],seen={};\n\n    for(var i=0;i<blocks.length;i++){\n        var b=blocks[i];\n\n        if(!/performerCardName|modelName/i.test(b))continue;\n\n        var a=phAnchor(b,/\\/(?:model|pornstar)\\//i);\n        if(!a)continue;\n\n        var url=phAbsUrl(a.href);\n        if(!url||seen[url])continue;\n\n        var name=phClassText(b,'modelName')||\n            phClassText(b,'performerCardName');\n\n        if(!name)name=phText(a.title);\n\n        name=phText(name);\n        if(!name)continue;\n\n        seen[url]=1;\n\n        var intro=[\n            phClassText(b,'videosNumber'),\n            phClassText(b,'viewsNumber')\n        ].filter(function(x){return !!x;}).join(' · ');\n\n        out.push({\n            name:name,\n            url:url,\n            cover:phAbsUrl(phImage(b)),\n            intro:intro\n        });\n    }\n\n    return out;\n}\n\nfunction phModelItems(html){\n    html=String(html||'');\n\n    var all=phMobileModelItems(html).concat(phOldModelItems(html));\n    var out=[],seen={};\n\n    for(var i=0;i<all.length;i++){\n        var x=all[i];\n\n        if(!x.url||seen[x.url])continue;\n\n        seen[x.url]=1;\n        out.push(x);\n    }\n\n    return out;\n}\n\n/* ==========================================================\n   频道列表解析\n   ========================================================== */\n\nfunction phChannelItems(html){\n    var blocks=phBlocks(html,'div','channelsListWrapper');\n    var out=[],seen={};\n\n    for(var i=0;i<blocks.length;i++){\n        var b=blocks[i];\n        var a=phAnchor(b,/\\/channels\\/[^\\/?#]+/i);\n\n        if(!a)continue;\n\n        var url=phAbsUrl(a.href).replace(/\\/+$/,'');\n        if(!url||seen[url])continue;\n\n        var name=phClassText(b,'channelNameWrapper');\n\n        if(!name)name=phClassText(b,'usernameLink');\n        if(!name)name=phAttr(a.tag,'title');\n\n        if(!name){\n            var im=b.match(/<img\\b[^>]*>/i);\n            if(im)name=phAttr(im[0],'alt');\n        }\n\n        name=phText(name);\n        if(!name)continue;\n\n        var info=phBlocks(b,'li','info');\n        var stats={subscribe:'',videos:'',views:''};\n\n        for(var j=0;j<info.length;j++){\n            var item=info[j];\n            var span=item.match(/<span\\b[^>]*>([\\s\\S]*?)<\\/span>/i);\n            var value=span?phText(span[1]):'';\n            var label=span?phText(item.replace(span[0],'')):phText(item);\n\n            if(/订阅者|subscribers?/i.test(label)){\n                stats.subscribe=value;\n            }else if(/视频播放量|video\\s*views|views/i.test(label)){\n                stats.views=value;\n            }else if(/视频|videos?/i.test(label)){\n                stats.videos=value;\n            }\n        }\n\n        seen[url]=1;\n\n        out.push({\n            name:name,\n            url:url,\n            cover:phAbsUrl(phImage(b)),\n            stats:stats\n        });\n    }\n\n    return out;\n}\n\n/* ==========================================================\n   频道主页名称\n   ========================================================== */\n\nfunction phChannelName(html){\n    html=String(html||'');\n\n    var name=phClassText(html,'channelName');\n\n    if(!name)name=phClassText(html,'usernameLink');\n\n    if(!name){\n        var m=html.match(/<h1\\b[^>]*>([\\s\\S]*?)<\\/h1>/i);\n        if(m)name=phText(m[1]);\n    }\n\n    if(!name){\n        var m2=html.match(/<title\\b[^>]*>([\\s\\S]*?)<\\/title>/i);\n\n        if(m2)name=phText(m2[1]).replace(/\\s*[-|].*$/,'');\n    }\n\n    return phText(name);\n}\n\n/* ==========================================================\n   频道主页头像\n   ========================================================== */\n\nfunction phChannelCover(html){\n    html=String(html||'');\n\n    var avatar=phClassHtml(html,'avatar');\n    var img=avatar?phImage(avatar):'';\n\n    if(!img){\n        var m=html.match(/<img\\b[^>]*(?:class=[\"'][^\"']*(?:channel|avatar)[^\"']*[\"']|alt=[\"'][^\"']*[\"'])[^>]*>/i);\n\n        if(m){\n            img=phAttr(m[0],'data-src')||phAttr(m[0],'src');\n        }\n    }\n\n    if(!img)img=phGetMeta(html,'og:image');\n\n    return img?phAbsUrl(img):'';\n}\n\n/* ==========================================================\n   通用列表输出\n   ========================================================== */\n\nfunction phToList(items){\n    if(!items||!items.length)return '';\n\n    var s='<ul>';\n\n    for(var i=0;i<items.length;i++){\n        var x=items[i];\n        var itemUrl=phAbsUrl(x.url);\n\n        s+='<li><a href=\"'+phEsc(itemUrl)+'\">';\n\n        if(x.cover){\n            s+='<img src=\"'+phEsc(x.cover)+'\"/>';\n        }\n\n        s+='<span>'+phEsc(x.name)+'</span>';\n        s+='<small>'+phEsc(x.intro||'')+'</small>';\n        s+='</a></li>';\n    }\n\n    return s+'</ul>';\n}\n\nfunction phParseVideos(html){\n    return phToList(phVideoItems(html));\n}\n\nfunction phParseModels(html){\n    return phToList(phModelItems(html));\n}\n\n/* ==========================================================\n   频道列表输出\n   ========================================================== */\n\nfunction phParseChannels(html){\n    var items=phChannelItems(html);\n\n    if(!items||items.length===0){\n        return '';\n    }\n\n    var s='<ul>';\n\n    for(var i=0;i<items.length;i++){\n        var x=items[i];\n        var st=x.stats||{};\n\n        s+='<li>';\n        s+='<a href=\"'+phEsc(x.url)+'\">';\n\n        if(x.cover){\n            s+='<img src=\"'+phEsc(x.cover)+'\"/>';\n        }\n\n        s+='<span>'+phEsc(x.name)+'</span>';\n        s+='</a>';\n\n        var subscribe=String(st.subscribe||'').trim();\n        var videos=String(st.videos||'').trim();\n\n        if(subscribe||videos){\n            var info='';\n\n            if(subscribe){\n                info+=subscribe+' 订阅者';\n            }\n\n            if(videos){\n                if(info)info+=' · ';\n                info+=videos+' 视频';\n            }\n\n            s+='<small class=\"ph-kind\">'+phEsc(info)+'</small>';\n        }\n\n        s+='</li>';\n    }\n\n    s+='</ul>';\n\n    return s;\n}\n\nfunction phParseList(html,type){\n    return String(type||'')==='channel'\n        ?phParseChannels(html)\n        :String(type||'')==='model'\n            ?phParseModels(html)\n            :phParseVideos(html);\n}\n\n/* ==========================================================\n   目录解析\n   ========================================================== */\n\nfunction phParseChapters(html){\n    var a=phVideoItems(html);\n\n    if(!a.length)return '';\n\n    var s='<ul>';\n\n    for(var i=0;i<a.length;i++){\n        s+='<li><a href=\"'+phEsc(a[i].url)+'\">'+\n            phEsc(a[i].name)+'</a></li>';\n    }\n\n    return s+'</ul>';\n}\n\n/* ==========================================================\n   演员作品地址备用生成\n   ========================================================== */\n\nfunction phGetModelVideosUrl(url){\n    var u=phAbsUrl(url).replace(/\\/+$/,'');\n\n    u=u.split('?')[0].split('#')[0].replace(/\\/+$/,'');\n\n    if(!u)return '';\n\n    if(/\\/(?:model|pornstar)\\/[^\\/]+\\/videos(?:\\/upload)?$/i.test(u)){\n        return u;\n    }\n\n    var pornstarMatch=u.match(/^(.*\\/pornstar\\/[^\\/]+)$/i);\n\n    if(pornstarMatch){\n        var pornstarBase=pornstarMatch[1];\n\n        if(/\\/ksu-colt$/i.test(pornstarBase)){\n            return pornstarBase+'/videos/upload';\n        }\n\n        return pornstarBase+'/videos';\n    }\n\n    var modelMatch=u.match(/^(.*\\/model\\/[^\\/]+)$/i);\n\n    if(modelMatch){\n        return modelMatch[1]+'/videos';\n    }\n\n    return u+'/videos';\n}\n\n/* ==========================================================\n   页面元信息\n   ========================================================== */\n\nfunction phGetMeta(html,key){\n    var re=/<meta\\b[^>]*>/ig,m;\n\n    while((m=re.exec(String(html||'')))!==null){\n        var t=m[0];\n        var k=phAttr(t,'property')||phAttr(t,'name');\n\n        if(k.toLowerCase()===String(key).toLowerCase()){\n            return phAttr(t,'content');\n        }\n    }\n\n    return '';\n}\n\nfunction phModelName(html){\n    return phClassText(html,'performerNameInfo')||\n        phClassText(html,'modelName')||\n        phClassText(html,'performerCardName');\n}\n\nfunction phPageTitle(html){\n    var m=String(html||'').match(/<title\\b[^>]*>([\\s\\S]*?)<\\/title>/i);\n\n    return m?phText(m[1]):'';\n}\n\nfunction phBaseUrl(url){\n    return phAbsUrl(url);\n}\n\n/* ==========================================================\nPornhub 动态线路测速\n线路来源：PH_dynamicLines()\n验证识别：PH_isChallenge()\n当前线路：ph_base\n不使用固定旧线路\n========================================================== */\n\n",
  "exploreUrl": [
    {
      "title": "🌎 网站首页",
      "url": "https://cn.pornhub365.com/enter?page={{page}}"
    },
    {
      "title": "💡 推荐视频",
      "url": "https://cn.pornhub365.com/recommended?page={{page}}"
    },
    {
      "title": "🎬 视频列表",
      "url": "https://cn.pornhub365.com/video?page={{page}}"
    },
    {
      "title": "🔥 最新视频",
      "url": "https://cn.pornhub365.com/video?o=mr&page={{page}}"
    },
    {
      "title": "👁 最多观看",
      "url": "https://cn.pornhub365.com/video?o=mv&page={{page}}"
    },
    {
      "title": "⭐ 最高评分",
      "url": "https://cn.pornhub365.com/video?o=tr&page={{page}}"
    },
    {
      "title": "⏱ 最长视频",
      "url": "https://cn.pornhub365.com/video?o=lg&page={{page}}"
    },
    {
      "title": "👤 演员列表",
      "url": "https://cn.pornhub365.com/pornstars?page={{page}}"
    },
    {
      "title": "📺 频道列表",
      "url": "https://cn.pornhub365.com/channels?o=rk&page={{page}}"
    },
    {
      "title": "📺 最新频道",
      "url": "https://cn.pornhub365.com/channels?o=mr&page={{page}}"
    },
    {
      "title": "📺 最多观看频道",
      "url": "https://cn.pornhub365.com/channels?o=mv&page={{page}}"
    },
    {
      "title": "📂 全部类别",
      "url": "https://cn.pornhub365.com/categories"
    },
    {
      "title": "🌐 法语",
      "url": "https://cn.pornhub365.com/language/french?page={{page}}"
    },
    {
      "title": "🌐 西班牙语",
      "url": "https://cn.pornhub365.com/language/spanish?page={{page}}"
    },
    {
      "title": "🌐 德语",
      "url": "https://cn.pornhub365.com/language/german?page={{page}}"
    },
    {
      "title": "🌐 意大利语",
      "url": "https://cn.pornhub365.com/language/italian?page={{page}}"
    },
    {
      "title": "🌐 俄语",
      "url": "https://cn.pornhub365.com/language/russian?page={{page}}"
    },
    {
      "title": "🌐 日语",
      "url": "https://cn.pornhub365.com/language/japanese?page={{page}}"
    },
    {
      "title": "🌐 阿拉伯语",
      "url": "https://cn.pornhub365.com/language/arabic?page={{page}}"
    },
    {
      "title": "🌐 葡萄牙语",
      "url": "https://cn.pornhub365.com/language/portuguese?page={{page}}"
    },
    {
      "title": "🌐 捷克语",
      "url": "https://cn.pornhub365.com/language/czech?page={{page}}"
    },
    {
      "title": "🌐 菲律宾语",
      "url": "https://cn.pornhub365.com/language/filipino?page={{page}}"
    },
    {
      "title": "🌐 泰语",
      "url": "https://cn.pornhub365.com/language/thai?page={{page}}"
    },
    {
      "title": "🌐 乌克兰语",
      "url": "https://cn.pornhub365.com/language/ukrainian?page={{page}}"
    },
    {
      "title": "🌐 波兰语",
      "url": "https://cn.pornhub365.com/language/polish?page={{page}}"
    },
    {
      "title": "🌐 荷兰语",
      "url": "https://cn.pornhub365.com/language/dutch?page={{page}}"
    },
    {
      "title": "🌐 印地语",
      "url": "https://cn.pornhub365.com/language/hindi?page={{page}}"
    },
    {
      "title": "🌐 中文",
      "url": "https://cn.pornhub365.com/language/chinese?page={{page}}"
    },
    {
      "title": "🌐 波斯语",
      "url": "https://cn.pornhub365.com/language/persian?page={{page}}"
    },
    {
      "title": "👤 演员类型 · 色情明星",
      "url": "https://cn.pornhub365.com/pornstars?performerType=pornstar&page={{page}}"
    },
    {
      "title": "👤 演员类型 · 素人模特",
      "url": "https://cn.pornhub365.com/pornstars?performerType=amateur&page={{page}}"
    },
    {
      "title": "👤 时间区段 · 每周",
      "url": "https://cn.pornhub365.com/pornstars?mp=w&page={{page}}"
    },
    {
      "title": "👤 时间区段 · 每年",
      "url": "https://cn.pornhub365.com/pornstars?mp=a&page={{page}}"
    },
    {
      "title": "👤 性别 · 男性",
      "url": "https://cn.pornhub365.com/pornstars?gender=male&page={{page}}"
    },
    {
      "title": "👤 性别 · 女性",
      "url": "https://cn.pornhub365.com/pornstars?gender=female&page={{page}}"
    },
    {
      "title": "👤 性别 · 变性女",
      "url": "https://cn.pornhub365.com/pornstars?gender=m2f&page={{page}}"
    },
    {
      "title": "👤 性别 · 变性男",
      "url": "https://cn.pornhub365.com/pornstars?gender=f2m&page={{page}}"
    },
    {
      "title": "👤 种族 · 亚洲",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=asian&page={{page}}"
    },
    {
      "title": "👤 种族 · 黑人",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=black&page={{page}}"
    },
    {
      "title": "👤 种族 · 印度裔",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=indian&page={{page}}"
    },
    {
      "title": "👤 种族 · 拉丁裔",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=latin&page={{page}}"
    },
    {
      "title": "👤 种族 · 中东裔",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=middle%20eastern&page={{page}}"
    },
    {
      "title": "👤 种族 · 混血",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=mixed&page={{page}}"
    },
    {
      "title": "👤 种族 · 白人",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=white&page={{page}}"
    },
    {
      "title": "👤 种族 · 其他",
      "url": "https://cn.pornhub365.com/pornstars?ethnicity=other&page={{page}}"
    },
    {
      "title": "👤 纹身 · 有纹身",
      "url": "https://cn.pornhub365.com/pornstars?tattoos=yes&page={{page}}"
    },
    {
      "title": "👤 纹身 · 无纹身",
      "url": "https://cn.pornhub365.com/pornstars?tattoos=no&page={{page}}"
    },
    {
      "title": "👤 发色 · 赤褐色",
      "url": "https://cn.pornhub365.com/pornstars?hair=auburn&page={{page}}"
    },
    {
      "title": "👤 发色 · 光头",
      "url": "https://cn.pornhub365.com/pornstars?hair=bald&page={{page}}"
    },
    {
      "title": "👤 发色 · 黑色",
      "url": "https://cn.pornhub365.com/pornstars?hair=black&page={{page}}"
    },
    {
      "title": "👤 发色 · 金色",
      "url": "https://cn.pornhub365.com/pornstars?hair=blonde&page={{page}}"
    },
    {
      "title": "👤 发色 · 棕色",
      "url": "https://cn.pornhub365.com/pornstars?hair=brunette&page={{page}}"
    },
    {
      "title": "👤 发色 · 灰色",
      "url": "https://cn.pornhub365.com/pornstars?hair=grey&page={{page}}"
    },
    {
      "title": "👤 发色 · 红色",
      "url": "https://cn.pornhub365.com/pornstars?hair=red&page={{page}}"
    },
    {
      "title": "👤 发色 · 多种颜色",
      "url": "https://cn.pornhub365.com/pornstars?hair=various&page={{page}}"
    },
    {
      "title": "👤 发色 · 其他",
      "url": "https://cn.pornhub365.com/pornstars?hair=other&page={{page}}"
    },
    {
      "title": "👤 穿环 · 有穿环",
      "url": "https://cn.pornhub365.com/pornstars?piercings=yes&page={{page}}"
    },
    {
      "title": "👤 穿环 · 无穿环",
      "url": "https://cn.pornhub365.com/pornstars?piercings=no&page={{page}}"
    },
    {
      "title": "👤 罩杯 · A罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=a&page={{page}}"
    },
    {
      "title": "👤 罩杯 · B罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=b&page={{page}}"
    },
    {
      "title": "👤 罩杯 · C罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=c&page={{page}}"
    },
    {
      "title": "👤 罩杯 · D罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=d&page={{page}}"
    },
    {
      "title": "👤 罩杯 · E罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=e&page={{page}}"
    },
    {
      "title": "👤 罩杯 · F-Z罩杯",
      "url": "https://cn.pornhub365.com/pornstars?cup=f-z&page={{page}}"
    },
    {
      "title": "👤 胸型 · Natural",
      "url": "https://cn.pornhub365.com/pornstars?breasttype=natural&page={{page}}"
    },
    {
      "title": "👤 胸型 · Fake",
      "url": "https://cn.pornhub365.com/pornstars?breasttype=fake&page={{page}}"
    }
  ],
  "lastUpdateTime": 1797588714582
}
var Jsoup = org.jsoup.Jsoup;
function phRoot(){var b='';try{b=String(source.get('ph_base')||'').trim();}catch(e){}if(!b){try{b=String(java.get('ph_base')||'').trim();}catch(e){}}if(!b)b=config.bookSourceUrl;if(!/^https?:\/\//i.test(b))b='https://'+b;var m=b.match(/^(https?:\/\/[^\/?#]+)/i);return m?m[1].replace(/\/+$/,''):'';}
function phUrl(u){
    u=String(u||'').trim();if(!u)return '';
    if(/^https?:\/\//i.test(u)){
        var m=u.match(/^https?:\/\/([^\/?#]+)([\s\S]*)$/i);
        var root=phRoot(),r=root.match(/^https?:\/\/([^\/?#]+)/i);
        var original=String(config.bookSourceUrl||'').match(/^https?:\/\/([^\/?#]+)/i);
        var host=m?m[1].toLowerCase().replace(/:\d+$/,''):'';
        var isOriginal=!!(original&&host===original[1].toLowerCase().replace(/:\d+$/,''));
        var isCurrent=!!(r&&host===r[1].toLowerCase().replace(/:\d+$/,''));
        if(m&&root&&(isOriginal||isCurrent))return root+(m[2]||'');
        return u;
    }
    if(u.indexOf('//')===0)return 'https:'+u;
    return phRoot()+(u.charAt(0)==='/'?u:'/'+u);
}
var phLastRequestError='';
function phReq(u,ref){
    u=phUrl(u);
    var h={'User-Agent':'Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36','Referer':ref||phRoot()+'/'};
    phLastRequestError='';
    for(var attempt=1;attempt<=2;attempt++){
        try{
            var r=java.connect(u,h,12000),body='';
            if(r&&typeof r.body==='function')body=String(r.body()||'');
            else if(r)body=String(r.body||'');
            if(body){if(attempt>1)java.log('[PH JS请求] 同一线路重试成功：'+u);return body;}
            phLastRequestError='empty_response';
            java.log('[PH JS请求] 第'+attempt+'次响应为空：'+u);
        }catch(e){
            phLastRequestError=/timeout|timed out|interrupted|cancel/i.test(String(e))?'timeout':'request_error';
            java.log('[PH JS请求] 第'+attempt+'次请求失败('+phLastRequestError+')：'+u+'；'+String(e).substring(0,180));
        }
        if(attempt===1)java.log('[PH JS请求] 同一线路重试一次，不切换线路');
    }
    return '';
}
function phPageDiagnosis(h){
    h=String(h||'');
    var title='',m=h.match(/<title\b[^>]*>([\s\S]*?)<\/title>/i);
    if(m)title=String(m[1]||'').replace(/<[^>]*>/g,' ').replace(/\s+/g,' ').trim().substring(0,100);
    var text=h.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,' ')
        .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi,' ')
        .replace(/<[^>]*>/g,' ').replace(/&nbsp;|&#160;/gi,' ')
        .replace(/&amp;/gi,'&').replace(/\s+/g,' ').trim();
    function count(re){var a=h.match(re);return a?a.length:0;}
    var markers={
        videoWrapper:count(/\bvideoWrapper\b/gi),
        jsVideoElement:count(/\bjs-video-element\b/gi),
        videoLinks:count(/view_video\.php[^"'<>]*viewkey=/gi),
        oldVideoCards:count(/\bpcVideoListItem\b/gi),
        pornstarWrap:count(/\bpornstarWrap\b/gi),
        performerCard:count(/\bperformerCard\b/gi),
        loginMarkers:count(/login|log-in|sign.?in|member.?login/gi)
    };
    var kind='';
    if(/leastFactor\s*\(|document\.cookie\s*=\s*["']KEY=|KEY\s*\+/i.test(h))kind='KEY验证页';
    else if(/cf-chl-|challenge-platform|Just a moment|Checking your browser|Enable JavaScript and cookies/i.test(h))kind='Cloudflare验证页';
    else if(/x-index-auth|继续访问|Continue to visit|Please click.{0,30}Continue/i.test(h))kind='站内访问确认页';
    else if(/访问过于频繁|Too many requests|请求过于频繁|Rate limit/i.test(text))kind='访问频率限制页';
    else if(/502 Bad Gateway|503 Service Unavailable|504 Gateway Time-out|500 Internal Server Error|Bad Gateway|Service Unavailable/i.test(text))kind='网关或服务器错误页';
    else if(/页面不存在|Page not found|404 Not Found/i.test(text))kind='404错误页';
    else if(h.length<1200)kind='未知短页面';
    else kind='未知页面';
    return {kind:kind,title:title,text:text.substring(0,240),length:h.length,markers:markers};
}
function phLogPageDiagnosis(h,where){
    var d=phPageDiagnosis(h);
    var snippet=d.text.replace(/[\r\n\t]+/g,' ').substring(0,220);
    var c=d.markers;
    java.log('[PH JS页面诊断] '+where+'；类型='+d.kind+'；长度='+d.length+'；标题='+(d.title||'(无)')+'；卡片标记 videoWrapper='+c.videoWrapper+', js-video-element='+c.jsVideoElement+', view_video链接='+c.videoLinks+', pcVideoListItem='+c.oldVideoCards+'；演员标记 pornstarWrap='+c.pornstarWrap+', performerCard='+c.performerCard+'；登录相关标记='+c.loginMarkers+'；正文片段='+(snippet||'(无)'));
    return d;
}
function phVerify(h){h=String(h||'');if(!h)return 'EMPTY';try{var t=PH_challengeType(h);if(t)return String(t);}catch(e){}if(/document\.cookie\s*=\s*["']KEY=|leastFactor\s*\(|onload\s*=\s*["']go\(\)/i.test(h))return 'KEY';if(/cf-chl-|challenge-platform|Just a moment|Checking your browser/i.test(h))return 'Cloudflare';if(/x-index-auth|继续访问|Continue to visit/i.test(h))return '站内验证';return '';}
function phValid(h,where){
    var t=phVerify(h);
    if(!t)return true;
    if(t==='EMPTY'){
        java.log('[PH JS请求失败] '+where+'：'+(phLastRequestError||'empty_response')+'；未将网络失败当作空列表');
        java.toast(phLastRequestError==='timeout'?'Pornhub请求超时，已在当前线路重试；请稍后再试':'Pornhub请求无响应，已在当前线路重试');
        return false;
    }
    phLogPageDiagnosis(h,where);
    java.log('[PH JS验证] '+where+'：'+t+'，HTML长度='+String(h||'').length);
    if(t==='KEY')java.toast('网站要求完成KEY浏览器验证，请打开当前线路验证页后重试');
    else java.toast('网站返回访问验证页：'+t);
    return false;
}
function phParsePageWithRetry(url,ref,where,parser){
    var html='',items=[],previousHtml=null;
    for(var attempt=1;attempt<=3;attempt++){
        html=phReq(url,ref);
        if(!phValid(html,where))return {html:'',items:[],failed:true};
        if(attempt>1&&html===previousHtml){
            phLogPageDiagnosis(html,where+'第'+attempt+'次收到与上次完全相同的页面');
            java.log('[PH JS空结果停止] '+where+'当前线路连续返回完全相同的HTML，停止重复请求；请检查页面卡片标记与视频链接数量；不自动切换线路');
            return {html:html,items:[],failed:true};
        }
        previousHtml=html;
        try{items=parser(html)||[];}catch(e){items=[];java.log('[PH JS解析] '+where+'解析异常：'+String(e));}
        if(items.length)return {html:html,items:items,failed:false};
        var diagnosis=phLogPageDiagnosis(html,where+'第'+attempt+'次解析为空');
        if(diagnosis.kind!=='未知页面'&&diagnosis.kind!=='未知短页面'){
            java.log('[PH JS空结果停止] '+where+'识别为'+diagnosis.kind+'，不再对该页面盲目重试；当前线路保持不变');
            if(diagnosis.kind==='访问频率限制页')java.toast('网站限制了当前线路的访问频率，请稍后再试');
            else if(diagnosis.kind==='网关或服务器错误页')java.toast('当前线路返回服务器错误，请稍后重试或手动选择其他线路');
            else if(diagnosis.kind==='404错误页')java.toast('当前线路返回404页面，请检查线路或页面地址');
            return {html:html,items:[],failed:true};
        }
        if(diagnosis.kind==='未知短页面'){
            java.log('[PH JS空结果停止] '+where+'返回未知短页面，避免重复请求；请根据标题和正文片段判断原因');
            return {html:html,items:[],failed:true};
        }
        if(attempt<3)java.log('[PH JS空结果重试] '+where+'第'+attempt+'次解析为0条，当前线路再次请求（最多重试2次）：'+url);
    }
    java.log('[PH JS空结果] '+where+'连续3次均未解析到项目；HTML长度='+String(html||'').length+'；页面诊断已在上方输出');
    return {html:html,items:items,failed:false};
}
function phItem(x,type){return {name:String(x.name||'未命名'),bookUrl:phUrl(x.url),coverUrl:phUrl(x.cover||''),intro:String(x.intro||''),kind:type||'',tocUrl:phUrl(x.url),type:4};}
function phSearchItems(h){var a=[];try{a=phModelItems(h)||[];}catch(e){}if(!a.length){try{a=phVideoItems(h)||[];}catch(e){}}return a;}
function phChapters(h){var a=[];try{a=phVideoItems(h)||[];}catch(e){}var out=[];for(var i=0;i<a.length;i++){if(a[i].url)out.push({title:String(a[i].name||('视频'+(i+1))),url:phUrl(a[i].url),tag:String(a[i].intro||''),coverUrl:phUrl(a[i].cover||''),type:4});}return out;}
function phPage(u,p){u=String(u||'').replace(/[?&]page=\d+/i,'').replace(/[?&]$/,'');return u+(u.indexOf('?')>=0?'&':'?')+'page='+(parseInt(p,10)||1);}
function phMeta(h,key){try{var d=Jsoup.parse(String(h||''));var x=d.selectFirst('meta[property="'+key+'"]');if(x)return String(x.attr('content')||'');x=d.selectFirst('meta[name="'+key+'"]');return x?String(x.attr('content')||''):'';}catch(e){return '';}}
function search(key,page){var u=phRoot()+'/video/search?search='+encodeURIComponent(String(key||''))+'&page='+(parseInt(page,10)||1);java.log('[PH JS搜索] '+u);var h=phReq(u,phRoot()+'/');if(!phValid(h,'搜索'))return [];var a=phSearchItems(h);java.log('[PH JS搜索] 结果数='+a.length);var out=[];for(var i=0;i<a.length;i++)out.push(phItem(a[i],a[i].videos?'演员':'视频'));return out;}
function phCategoryItems(html){
    html=String(html||'');
    var cards=phBlocks(html,'li','catPic'),out=[],seen={};
    function add(href,name,cover,intro){
        href=String(href||'').trim();name=phText(name||'');
        if(!href||!name)return;
        var full=phAbsUrl(href),key=full.toLowerCase();
        if(seen[key])return;
        seen[key]=1;out.push({name:name,url:full,cover:cover||'',intro:intro||''});
    }
    for(var i=0;i<cards.length;i++){
        var block=cards[i],titleBlock=phClassHtml(block,'categoryTitleWrapper')||block;
        var anchors=titleBlock.match(/<a\b[^>]*>[\s\S]*?<\/a>/ig)||[];
        var parentHref='',parentName='';
        for(var j=0;j<anchors.length;j++){
            if(/<strong\b/i.test(anchors[j])||!parentHref){
                var at=anchors[j].match(/^<a\b[^>]*>/i);
                if(at){parentHref=phAttr(at[0],'href');parentName=phText(anchors[j]);}
                if(parentHref)break;
            }
        }
        var cover=phImage(block),count='';
        var cm=block.match(/<span\b[^>]*class=["'][^"']*\bvideoCount\b[^"']*["'][^>]*>([\s\S]*?)<\/span>/i);
        if(cm)count=phText(cm[1]);
        add(parentHref,parentName,cover,count);
        var subs=phBlocks(block,'div','subcatsNoScroll');
        for(var si=0;si<subs.length;si++){
            var sas=subs[si].match(/<a\b[^>]*>[\s\S]*?<\/a>/ig)||[];
            for(var ai=0;ai<sas.length;ai++){
                var tag=sas[ai].match(/^<a\b[^>]*>/i);if(!tag)continue;
                var href=phAttr(tag[0],'href'),name=phText(sas[ai]);
                add(href,(parentName?parentName+' · ':'')+name,phImage(sas[ai])||cover,'');
            }
        }
    }
    java.log('[PH JS类别] 主子类别解析数量='+out.length);
    return out;
}
function explore(url,page){
    var u=String(url||phRoot()+'/recommended');
    var actorEntry=u.match(/[?&]_actor_book=([^&#]+)/i);
    if(actorEntry){
        var actorPath='';
        try{actorPath=decodeURIComponent(actorEntry[1]);}catch(actorDecodeError){actorPath=actorEntry[1];}
        actorPath=String(actorPath||'').trim().split('?')[0].split('#')[0].replace(/\/+$/,'');
        if(!/^\/(?:model|pornstar)\/[a-zA-Z0-9_-]+$/i.test(actorPath)){
            java.log('[PH JS演员虚拟书籍] 演员路径无效：'+actorPath);
            return [];
        }
        var actorPageUrl=phRoot()+actorPath;
        java.log('[PH JS演员虚拟书籍] 开始建立演员主页卡片：'+actorPageUrl);
        var actorResult=phParsePageWithRetry(actorPageUrl,phRoot()+'/','演员主页',function(h){
            var actorName='',actorCover='';
            try{
                var doc=Jsoup.parse(String(h||''),actorPageUrl);
                var nameNode=doc.selectFirst('.performerNameInfo, .modelName, .performerCardName, h1');
                if(nameNode)actorName=String(nameNode.text()||'').trim();
                if(!actorName)actorName=phMeta(h,'og:title')||phPageTitle(h);
                actorName=String(actorName||'').replace(/\s*[-|｜].*$/,'').trim();
                /* 与旧版 Pornhub.json 保持一致：先查 avatarWrapper，再查 userAvatar 原始 HTML。 */
                var avatarWrapper=String(h||'').match(
                    /<div\b[^>]*class=["'][^"']*\bavatarWrapper\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i
                );
                if(avatarWrapper){
                    var wrapperImg=avatarWrapper[1].match(/<img\b[^>]*>/i);
                    if(wrapperImg){
                        actorCover=phAttr(wrapperImg[0],'src')||
                            phAttr(wrapperImg[0],'data-src')||
                            phAttr(wrapperImg[0],'data-thumb_url');
                    }
                }
                if(!actorCover){
                    var userAvatarMatch=String(h||'').match(
                        /<img\b[^>]*class=["'][^"']*\buserAvatar\b[^"']*["'][^>]*>/i
                    );
                    if(userAvatarMatch){
                        actorCover=phAttr(userAvatarMatch[0],'src')||
                            phAttr(userAvatarMatch[0],'data-src')||
                            phAttr(userAvatarMatch[0],'data-thumb_url');
                    }
                }
                if(!actorCover)actorCover=phMeta(h,'og:image')||'';
                if(!actorCover){
                    var avatarMatch=String(h||'').match(
                        /<img\b[^>]*(?:class=["'][^"']*(?:pornstar|avatar|profile)[^"']*["'][^>]*)>/i
                    );
                    if(avatarMatch){
                        actorCover=phAttr(avatarMatch[0],'data-src')||
                            phAttr(avatarMatch[0],'data-thumb_url')||
                            phAttr(avatarMatch[0],'src');
                    }
                }
            }catch(actorParseError){
                java.log('[PH JS演员虚拟书籍] 演员资料解析异常：'+String(actorParseError));
            }
            if(!actorCover)actorCover=phMeta(h,'og:image');
            if(!actorName){
                var slug=actorPath.substring(actorPath.lastIndexOf('/')+1);
                actorName=slug.replace(/[-_]+/g,' ');
            }
            actorCover=actorCover?phUrl(actorCover):'';
            java.log('[PH JS演员虚拟书籍] 演员名称='+actorName+'；头像='+(actorCover?'已提取':'无'));
            /* 这里只返回一张指向干净演员主页的卡片。点击卡片后 getBookInfo 建立演员虚拟书籍，目录由 getBookInfo 指向 /videos。 */
            return [{name:actorName,url:actorPageUrl,cover:actorCover,intro:'演员主页 · 可收藏'}];
        });
        if(actorResult.failed||!actorResult.items.length)return [];
        return [phItem(actorResult.items[0],'演员')];
    }
    u=u.replace(/\{\{page\}\}/g,String(parseInt(page,10)||1));
    if(!/[?&]page=\d+/i.test(u)&&! /\/categories\/?$/i.test(u))u=phPage(u,page);
    u=phUrl(u);
    java.log('[PH JS发现] '+u);
    var result=phParsePageWithRetry(u,phRoot()+'/','发现',function(h){
        var a=[];
        if(/\/categories\/?(?:\?|$)/i.test(u)){
            try{a=phCategoryItems(h)||[];}
            catch(categoryError){java.log('[PH JS解析异常] 类别解析：'+String(categoryError));}
        }
        if(!a.length&&/\/channels(?:\?|$)/i.test(u)){
            try{a=phChannelItems(h)||[];}
            catch(e){java.log('[PH JS解析异常] 频道解析：'+String(e));}
        }
        if(!a.length){
            try{a=phModelItems(h)||[];}
            catch(e){java.log('[PH JS解析异常] 演员解析：'+String(e));}
        }
        if(!a.length){
            try{a=phVideoItems(h)||[];}
            catch(e){java.log('[PH JS解析异常] 视频解析：'+String(e));}
        }
        java.log('[PH JS发现解析汇总] 发现页解析最终条数='+a.length);
        return a;
    });
    if(result.failed)return [];
    var a=result.items,out=[];
    for(var i=0;i<a.length;i++)out.push(phItem(a[i],/\/channels/i.test(u)?'频道':(/pornstar|model/i.test(String(a[i].url))?'演员':'视频')));
    return out;
}
function phBookInfoEscape(s){return String(s==null?'':s).replace(/&/g,'&amp;').replace(/"/g,'&quot;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/'/g,'&#39;');}
function phBookInfoButton(label,color,url,title){var action='java.open("explore",'+JSON.stringify(String(url||''))+','+JSON.stringify(String(title||label||''))+')';return '<div style="margin:6px 0;"><button type="button" style="display:inline-block;width:100%;min-height:40px;padding:8px;background-color:'+color+';color:#fff;border-radius:7px;font-size:14px;border:none;text-align:center;">'+phBookInfoEscape(label)+'@onclick:'+action+'</button></div>';}
function phBookInfoActorButtons(html,root){
    var out='',seen={},actorCount=0,channelCount=0,doc;
    try{doc=Jsoup.parse(String(html||''),String(root||phRoot())+'/');}catch(e){return '';}
    function addActor(href,name,prefix){
        var m=String(href||'').match(new RegExp('/(pornstar|model)/([^/?#]+)','i'));
        if(!m)return '';
        var type=String(m[1]||'').toLowerCase(),slug=String(m[2]||'');
        while(slug.charAt(slug.length-1)==='/')slug=slug.substring(0,slug.length-1);
        if(!slug||/^(videos|upload)$/i.test(slug))return '';
        var path='/'+type+'/'+slug,key=path.toLowerCase();
        if(seen[key])return '';
        var label=String(name||'').trim()||slug.replace(/[-_]+/g,' ');
        if(!label)return '';
        seen[key]=1;actorCount++;
        return phBookInfoButton((prefix||'👤 演员：')+label,'#1976d2',root+'/?_actor_book='+encodeURIComponent(path),label+'的演员主页');
    }
    function addChannel(href,name){
        var m=String(href||'').match(new RegExp('/channels/([^/?#]+)','i'));
        if(!m)return '';
        var slug=m[1],path='/channels/'+slug,key=path.toLowerCase();
        if(seen[key])return '';
        var label=String(name||'').trim()||slug.replace(/[-_]+/g,' ');
        seen[key]=1;channelCount++;
        return phBookInfoButton('📺 频道：'+label,'#00897b',root+path+'/videos',label+'的频道视频');
    }
    try{
        var users=doc.select('div.userInfoContainer a[href]');
        for(var i=0;i<users.size();i++){
            var a=users.get(i),href=String(a.attr('href')||''),name=String(a.text()||'').trim();
            var ch=addChannel(href,name);
            if(ch){out+=ch;continue;}
            out+=addActor(href,name,'👤 演员：');
        }
    }catch(e1){}
    try{
        var casts=doc.select('div.pornstarsWrapper .tags a[href]');
        for(var j=0;j<casts.size();j++){
            var ca=casts.get(j);
            out+=addActor(String(ca.attr('href')||''),String(ca.text()||'').trim(),'🎭 参演演员：');
        }
    }catch(e2){}
    try{java.log('[PH简介演员按钮] 频道='+channelCount+'；演员='+actorCount);}catch(logError){}
    return out;
}
function phLegacyDetailCover(h,u){
    h=String(h||'');
    u=String(u||'');
    if(/\/channels\/[^\/?#]+/i.test(u)){
        return phChannelCover(h);
    }
    var cover=phGetMeta(h,'og:image')||phGetMeta(h,'twitter:image')||'';
    /* 完全沿用旧版类别页封面回退规则 */
    if(!cover&&(/\/categories\//i.test(u)||/[?&]c=\d+/i.test(u)||/\/video\/incategories\//i.test(u)||/\/(?:sfw|interactive|popularwithwomen)/i.test(u))){
        var first=phVideoItems(h);
        if(first&&first.length)cover=first[0].cover||first[0].img||'';
        if(!cover){
            var im=h.match(/<img\b[^>]*(?:data-src|data-thumb|data-image|src)=["'][^"']+["'][^>]*>/i);
            if(im)cover=phAttr(im[0],'data-src')||phAttr(im[0],'data-thumb')||phAttr(im[0],'data-image')||phAttr(im[0],'src');
        }
    }
    return cover?phAbsUrl(cover):'';
}
function getBookInfo(book){
    var u=phUrl(String(book.bookUrl||''));
    if(u.indexOf('/view_video.php')>=0){try{source.put('ph_verify_url',u);java.put('ph_verify_url',u);}catch(e){}}
    var h=phReq(u,phRoot()+'/');
    if(!phValid(h,'详情'))return {name:String(book.name||''),intro:String(book.intro||''),coverUrl:'',tocUrl:u,type:4};
    var title=phMeta(h,'og:title'),description=phMeta(h,'og:description');
    var cover=phLegacyDetailCover(h,u);
    var intro=phBookInfoActorButtons(h,phRoot());
    if(description)intro+='<div style="margin-top:10px;">'+phBookInfoEscape(description)+'</div>';
    if(intro)intro='<usehtml>'+intro+'</usehtml>';
    else intro=description||String(book.intro||'');
    var toc=u;
    if(u.indexOf('/pornstar/')>=0||u.indexOf('/model/')>=0)toc=phGetModelVideosUrl(u);
    if(u.indexOf('/channels/')>=0)toc=u.replace(/\/+$/,'')+'/videos';
    return {name:title||String(book.name||''),intro:intro,coverUrl:cover?phAbsUrl(cover):'',tocUrl:toc,type:4};
}
function getChapters(book){var u=phUrl(String(book.tocUrl||book.bookUrl||''));if(/\/view_video\.php(?:\?|$)/i.test(u)){try{source.put('ph_verify_url',u);java.put('ph_verify_url',u);}catch(e){}}if(/\/view_video\.php(?:\?|$)/i.test(u)){var title=String(book.name||'').trim()||'视频播放';var one=[{title:title,url:u,tag:String(book.intro||''),coverUrl:phUrl(String(book.coverUrl||'')),type:4}];java.log('[PH JS目录] 单视频详情页，直接建立播放章节：'+title+'；章节数量=1');return one;}if(/\/(?:pornstar|model)\/[^/?#]+\/?$/i.test(u))u=phGetModelVideosUrl(u);if(/\/channels\/[^/?#]+\/?$/i.test(u))u=u.replace(/\/+$/,'')+'/videos';var p=1,m=u.match(/[?&]page=(\d+)/i);if(m)p=parseInt(m[1],10)||1;var req=/[?&]page=\d+/i.test(u)?u:phPage(u,p);java.log('[PH JS目录] '+req);var pageResult=phParsePageWithRetry(req,phRoot()+'/','目录',function(html){return phChapters(html);});if(pageResult.failed)return [];var h=pageResult.html,out=pageResult.items,seen={};for(var i=0;i<out.length;i++)seen[out[i].url]=1;try{var d=Jsoup.parse(h,req);var links=d.select('a[href*="page="]');var max=p;for(var k=0;k<links.size();k++){var mm=String(links.get(k).attr('abs:href')).match(/[?&]page=(\d+)/i);if(mm)max=Math.max(max,parseInt(mm[1],10)||p);}}catch(e){var max=p;}for(var n=p+1;n<=Math.min(max,p+4);n++){var nextUrl=phPage(u,n);var nextResult=phParsePageWithRetry(nextUrl,req,'目录分页',function(html){return phChapters(html);});if(nextResult.failed||!nextResult.items.length)break;var more=nextResult.items;for(var j=0;j<more.length;j++)if(!seen[more[j].url]){seen[more[j].url]=1;out.push(more[j]);}}java.log('[PH JS目录] 章节数量='+out.length);return out;}
function getContent(chapter,book,nextChapterUrl){var page=phUrl(String(chapter.url||''));var h=phReq(page,phRoot()+'/');if(!phValid(h,'播放解析'))return '';var arr=[],pos=Math.max(0,h.indexOf('mediaDefinitions')),count=0;while(pos<h.length&&count<100){var vp=h.indexOf('videoUrl',pos);if(vp<0)break;var obj=h.substring(Math.max(0,vp-500),Math.min(h.length,vp+1200));var m=obj.match(/["']videoUrl["']\s*:\s*["']([^"']+)["']/);if(m){var u=m[1].replace(/\\\//g,'/').replace(/&amp;/g,'&').replace(/\\u0026/g,'&');var q=(obj.match(/["']quality["']\s*:\s*["']([^"']+)["']/)||[])[1]||'';var ht=(obj.match(/["']height["']\s*:\s*(\d+)/)||[])[1]||'';var hm=u.match(/(?:^|[/_])(\d{3,4})P(?:[_/.?]|$)/i);var n=parseInt(ht,10)||(hm?parseInt(hm[1],10):0);var label=n>=2160?'4K':n>=1000?'1080P':n>=700?'720P':n>=450?'480P':n>=200?'240P':((q.match(/\d{3,4}\s*P?/i)||[])[0]||'');if(label&&/\.m3u8(?:[?#]|$)/i.test(u)){var dup=false;for(var z=0;z<arr.length;z++)if(arr[z].label===label)dup=true;if(!dup)arr.push({label:label,url:u});}}pos=vp+8;count++;}var rank={'4K':2160,'1080P':1080,'720P':720,'480P':480,'240P':240};arr.sort(function(a,b){return rank[b.label]-rank[a.label];});if(!arr.length){java.log('[PH JS播放] 未找到HLS清晰度');return '';}var src=[];for(var i=0;i<arr.length;i++)src.push({label:arr[i].label,url:phUrl(arr[i].url),headers:{Referer:page,'User-Agent':'Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36'}});return 'LEGADO_VIDEO_QUALITY_V1:'+JSON.stringify({sources:src});}

function PH_fetchPublishedLines(pubInput){
    var pub=String(pubInput||'').trim();
    if(!pub){try{pub=String(java.get('pub')||source.get('pub')||'').trim();}catch(e){}}
    if(!pub)pub='https://x99dh.github.io/';
    if(!/^https?:\/\//i.test(pub))pub='https://'+pub;
    pub=pub.replace(/\/+$/,'');
    var navs=[pub];
    if(pub.toLowerCase()!=='https://x99dh.github.io')navs.push('https://x99dh.github.io');
    navs.push('https://x99dh.pages.dev');
    var headers=JSON.stringify({
        'User-Agent':'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36',
        'Accept-Language':'zh-CN,zh;q=0.9'
    });
    var data=null,errors=[];
    for(var n=0;n<navs.length;n++){
        try{
            var response=java.connect(navs[n],headers,15000);
            var html='';
            if(response&&typeof response.body==='function')html=String(response.body()||'');
            else if(response)html=String(response.body||'');
            var m=html.match(/encodedData\s*=\s*(['"])([^'"]+)\1/);
            if(!m){errors.push(navs[n]+':未找到encodedData');continue;}
            var decoded=String(java.base64Decode(m[2]));
            try{decoded=decodeURIComponent(decoded);}catch(e){}
            var parsed=JSON.parse(decoded);
            if(!parsed||!parsed.length){errors.push(navs[n]+':数据为空');continue;}
            data=parsed;
            break;
        }catch(e){
            errors.push(navs[n]+':'+String(e).substring(0,70));
            try{java.log('[PH JS线路] 发布页请求失败：'+e);}catch(e2){}
        }
    }
    if(!data){
        java.toast('线路获取失败：'+errors.join('；').substring(0,130));
        java.log('[PH JS线路] '+errors.join(' | '));
        return false;
    }
    var item=null,names=[];
    for(var i=0;i<data.length;i++){
        var nm=String(data[i]&&data[i].name||'');
        names.push(nm);
        if(/porn[\s_-]*hub/i.test(nm)){item=data[i];break;}
    }
    if(!item){
        java.toast('发布页没有找到 Pornhub 项目');
        java.log('[PH JS线路] 发布页项目：'+names.join(','));
        return false;
    }
    function rootOf(value){
        var u=String(value||'').trim();
        if(!u)return '';
        if(!/^https?:\/\//i.test(u))u='https://'+u;
        var mm=u.match(/^(https?:\/\/[^\/?#]+)/i);
        return mm?mm[1].replace(/\/+$/,'').toLowerCase():'';
    }
    var lines=[],entries=item.urls||[];
    if(!Array.isArray(entries))entries=[entries];
    for(var k=0;k<entries.length;k++){
        var value='';
        if(typeof entries[k]==='string')value=entries[k];
        else if(entries[k])value=entries[k].url||entries[k].domain||'';
        var root=rootOf(value);
        if(!root)continue;
        var exists=false;
        for(var j=0;j<lines.length;j++)if(lines[j].toLowerCase()===root.toLowerCase())exists=true;
        if(!exists)lines.push(root);
    }
    var def=rootOf(item.url||'');
    if(def){
        var found=false;
        for(var z=0;z<lines.length;z++)if(lines[z].toLowerCase()===def.toLowerCase())found=true;
        if(!found)lines.unshift(def);
    }
    if(!lines.length){java.toast('Pornhub 项目中没有有效线路');return false;}
    try{java.put('pub',pub);source.put('pub',pub);}catch(e){}
    var saved=JSON.stringify(lines);
    try{java.put('ph_lines',saved);}catch(e){}
    try{source.put('ph_lines',saved);}catch(e){}
    java.log('[PH JS线路] 发布页获取成功，线路数='+lines.length+'；当前 ph_base 保持不变');
    java.toast('已获取 '+lines.length+' 条线路，请在下方手动选择');
    return saved;
}
function PH_readPublishedLines(rawInput){
    var candidates=[],bestRaw='[]',bestLines=[];
    try{if(rawInput)candidates.push(String(rawInput));}catch(e){}
    try{var sv=source.get('ph_lines');if(sv)candidates.push(String(sv));}catch(e){}
    try{var jv=java.get('ph_lines');if(jv)candidates.push(String(jv));}catch(e){}
    for(var i=0;i<candidates.length;i++){
        var parsed=[];
        try{parsed=JSON.parse(candidates[i])||[];}catch(e){parsed=[];}
        if(Object.prototype.toString.call(parsed)==='[object Array]' && parsed.length>bestLines.length){
            bestLines=parsed;
            bestRaw=candidates[i];
        }
    }
    return {raw:bestRaw,lines:bestLines};
}
function PH_selectPublishedLine(index,rawInput){
    var stored=PH_readPublishedLines(rawInput);
    var raw=stored.raw;
    var lines=stored.lines;
    index=parseInt(index,10);
    if(isNaN(index)||index<0||index>=lines.length){java.toast('线路序号无效');return;}
    var u=String(lines[index]||'').trim();
    if(!/^https?:\/\//i.test(u))u='https://'+u;
    var m=u.match(/^(https?:\/\/[^\/?#]+)/i);
    if(!m){java.toast('线路地址无效');return;}
    u=m[1].replace(/\/+$/,'');
    try{source.put('ph_base',u);}catch(e){}
    try{java.put('ph_base',u);}catch(e){}
    java.log('[PH JS线路] 已写入当前线路：'+u);
    java.toast('已选择线路 '+(index+1)+'：'+u.replace(/^https?:\/\//i,''));
    /* 不调用 reLoginView(false)：避免强制重建登录面板时丢失本次 state */
    try{java.refreshExplore();}catch(e){}
    return u;
}
/* 逐条测速当前发布页线路；仅记录结果，绝不修改 ph_base */
function PH_speedPublishedLines(rawInput){
    var lines=[];
    try{if(rawInput)lines=JSON.parse(String(rawInput))||[];}catch(e){}
    if(!lines.length)lines=PH_dynamicLines();
    if(!lines.length){java.toast('请先获取 Pornhub 线路');return {okCount:0,bestIndex:-1};}
    java.toast('开始测试 '+lines.length+' 条线路（不会自动切换）');
    var bestIndex=-1,bestMs=999999,okCount=0;
    for(var i=0;i<lines.length;i++){
        var root=String(lines[i]||'').trim();
        if(!/^https?:\/\//i.test(root))root='https://'+root;
        var m=root.match(/^(https?:\/\/[^\/?#]+)/i);
        root=m?m[1].replace(/\/+$/,''):'';
        var elapsed=999999,body='',valid=false,begin=(new Date()).getTime();
        if(root){
            try{
                var response=java.connect(root+'/enter',JSON.stringify({
                    'User-Agent':'Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36',
                    'Referer':root+'/'
                }),12000);
                elapsed=(new Date()).getTime()-begin;
                if(elapsed<1)elapsed=1;
                if(response&&typeof response.body==='function')body=String(response.body()||'');
                else if(response)body=String(response.body||response||'');
                var challenge=false;
                try{challenge=PH_isChallenge(body);}catch(e){challenge=!body||/x-index-auth|leastFactor|cf-chl-|challenge-platform|Just a moment|Checking your browser/i.test(body);}
                var serverError=/service unavailable|bad gateway|gateway timeout|access denied|cloudflare challenge|attention required/i.test(body);
                valid=body.length>1000&&!challenge&&!serverError;
            }catch(e){
                elapsed=(new Date()).getTime()-begin;
                try{java.log('[PH测速] 线路'+(i+1)+'请求异常：'+String(e));}catch(e2){}
            }
        }
        var status=valid?(elapsed+'ms'):'不可用';
        try{source.put('ph_sp'+(i+1),status);}catch(e){}
        try{java.put('ph_sp'+(i+1),status);}catch(e){}
        if(valid){
            okCount++;
            if(elapsed<bestMs){bestMs=elapsed;bestIndex=i;}
            try{java.log('[PH测速] 线路'+(i+1)+' '+root+'：'+elapsed+'ms，响应长度：'+body.length);}catch(e){}
        }else{
            try{java.log('[PH测速] 线路'+(i+1)+' '+root+'测试失败，响应长度：'+body.length);}catch(e){}
        }
    }
    try{source.put('ph_best_line',String(bestIndex));source.put('ph_best_ms',String(bestMs));}catch(e){}
    try{java.put('ph_best_line',String(bestIndex));java.put('ph_best_ms',String(bestMs));}catch(e){}
    if(bestIndex>=0)java.toast('最快线路：线路'+(bestIndex+1)+'，'+bestMs+'ms；仅测速，未切换当前线路');
    else java.toast('所有线路测速失败；当前线路保持不变');
    return {okCount:okCount,bestIndex:bestIndex,bestMs:bestMs};
}

function loginUi(state){
    state=state||{};
    var v='',pub='',raw='',lines=[];
    try{v=String(source.get('ph_base')||java.get('ph_base')||state.ph_base||'');}catch(e){try{v=String(state.ph_base||'');}catch(e2){}}
    try{pub=String(state.pub||java.get('pub')||source.get('pub')||'https://x99dh.github.io/');}catch(e){pub='https://x99dh.github.io/';}
    /* 分别检查 state/source/java 三份数据，选取有效且内容最多的线路列表 */
    var storedLines=PH_readPublishedLines(state.ph_lines||'');
    raw=storedLines.raw;
    lines=storedLines.lines;
    try{
        java.log('[PH JS线路诊断] loginUi渲染：state线路数据='+(state.ph_lines?String(state.ph_lines).length:0)
            +'字符，存储数据='+String(raw||'').length+'字符，解析线路数='+lines.length
            +'，当前线路='+String(v||''));
    }catch(e){}
    var bestIndex=-1;
    try{bestIndex=parseInt(PH_getStore('ph_best_line'),10);}catch(e){}
    var rows=[
        {name:'Pornhub 发布页地址',type:'text',key:'pub',default:pub,helpText:'默认使用 X99 发布页，可修改备用发布页地址'},
        {name:'获取最新线路',type:'button',action:'fetchLines'},
        {name:'测速全部线路（不自动切换）',type:'button',action:'speedLines'},
        {name:'当前使用线路',type:'text',key:'ph_base',default:v||config.bookSourceUrl,helpText:'只有手动选择线路才会改变当前线路'},
        {name:'打开当前作品浏览器验证',type:'button',action:'openVerify'}
    ];
    if(lines.length){
        rows.push({name:'线路列表（点击手动切换）',type:'label',text:'共 '+lines.length+' 条；测速只标记最快线路，不改变当前线路'});
        for(var i=0;i<lines.length;i++){
            var line=String(lines[i]||''),status='';
            try{status=String(PH_getStore('ph_sp'+(i+1))||'');}catch(e){}
            var selected=v&&line.toLowerCase()===v.toLowerCase();
            var fastest=(bestIndex===i);
            rows.push({name:(selected?'▶ 当前 ':'')+(fastest?'⚡最快 ':'')+'线路'+(i+1)+'：'+line.replace(/^https?:\/\//i,'')+(status?' · '+status:''),type:'button',action:'useLine:'+i});
        }
    }else{
        rows.push({name:'尚未获取线路',type:'label',text:'点击“获取最新线路”后，可测速并手动选择'});
    }
    /* 返回符合 loginUi v2 的 rows JSON */
    return JSON.stringify({rows:rows});
}
function loginAction(action,state,form){
    if(action==='speedLines'){
        var stored=PH_readPublishedLines(state&&state.ph_lines||'');
        var result=PH_speedPublishedLines(stored.raw);
        var raw=stored.raw||JSON.stringify(PH_dynamicLines());
        return {state:{ph_lines:raw,ph_base:String(PH_getStore('ph_base')||state.ph_base||''),speedUpdated:1,bestIndex:result.bestIndex}};
    }
    if(action==='fetchLines'){
        var pub='',raw='[]',base='';
        try{pub=String(form.pub||'').trim();}catch(e){}
        var fetched=PH_fetchPublishedLines(pub);
        var ok=!!fetched;
        if(ok){
            /* 直接接收获取函数返回的线路 JSON，避免依赖持久化读取 */
            raw=String(fetched);
            try{java.put('ph_lines',raw);}catch(e){}
            try{source.put('ph_lines',raw);}catch(e){}
            try{java.put('pub',pub);source.put('pub',pub);}catch(e){}
            try{base=String(state.ph_base||java.get('ph_base')||source.get('ph_base')||'');}catch(e){}
        }
        var verifyLines=[];
        try{verifyLines=JSON.parse(raw)||[];}catch(e){}
        try{
            java.log('[PH JS线路诊断] loginAction获取结果：ok='+ok
                +'，返回数据长度='+String(raw||'').length
                +'，解析线路数='+verifyLines.length
                +'，发布页='+pub);
        }catch(e){}
        /* 直接把线路数组交给下一次 loginUi 渲染，不依赖外部强制刷新 */
        return {state:{ph_lines:raw,pub:pub,ph_base:base,linesUpdated:ok?1:0}};
    }
    if(String(action).indexOf('useLine:')===0){
        var idx=String(action).substring(8);
        var stateLines='';
        try{stateLines=String(state.ph_lines||'');}catch(e){}
        var selected=String(PH_selectPublishedLine(idx,stateLines)||'');
        if(!selected){try{selected=String(java.get('ph_base')||source.get('ph_base')||state.ph_base||'');}catch(e){}}
        var retained=PH_readPublishedLines(stateLines);
        var rawLines=retained.raw;
        return {state:{selectedLine:idx,ph_base:selected,ph_lines:rawLines}};
    }
    if(action==='openVerify'){
        var r=phRoot(),target='';
        try{target=String(PH_getStore('ph_verify_url')||'');}catch(e){}
        if(!target||!/^https?:\/\//i.test(target))target=r+'/recommended?page=1';
        else target=phUrl(target);
        java.log('[PH JS验证] 内置浏览器打开验证目标：'+target);
        java.startBrowser(target,'Pornhub 作品验证');
        return {state:state||{}};
    }
    throw '未知操作';
}

