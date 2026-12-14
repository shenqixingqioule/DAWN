'use strict';

/**
 * 零依赖静态服务器：node serve.js [端口] [目录]
 * 仅用于本地预览，生产环境把 web/ 目录丢到任意静态托管即可。
 */

const http = require('http');
const fs = require('fs');
const path = require('path');

const port = Number(process.argv[2] || 8099);
const root = path.resolve(__dirname, '..');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.jsonl': 'text/plain; charset=utf-8',
  '.gz': 'application/gzip',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.txt': 'text/plain; charset=utf-8'
};

const server = http.createServer((req, res) => {
  const urlPath = decodeURIComponent((req.url || '/').split('?')[0]);

  // 根路径重定向到 /web/，保证相对资源路径正确解析
  if (urlPath === '/' || urlPath === '/web' || urlPath === '/web/') {
    res.writeHead(302, { Location: '/web/index.html' });
    res.end();
    return;
  }

  let filePath = path.join(root, urlPath);

  if (!filePath.startsWith(root)) {
    res.writeHead(403);
    res.end('Forbidden');
    return;
  }

  fs.stat(filePath, (err, stat) => {
    if (err || !stat.isFile()) {
      const ext = path.extname(filePath).toLowerCase();
      if (ext && ext !== '.html') {
        res.writeHead(404);
        res.end('Not Found');
        return;
      }
      filePath = path.join(root, 'web', 'index.html');
    }
    fs.readFile(filePath, (readErr, data) => {
      if (readErr) {
        res.writeHead(404);
        res.end('Not Found');
        return;
      }
      res.writeHead(200, {
        'Content-Type': MIME[path.extname(filePath).toLowerCase()] || 'application/octet-stream',
        'Cache-Control': 'no-cache'
      });
      res.end(data);
    });
  });
});

server.listen(port, '127.0.0.1', () => {
  console.log('Mindustry 资料库: http://127.0.0.1:' + port + '/');
});
