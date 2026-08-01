# Search Engine Front

代码仓库搜索引擎前端，默认运行在 `http://localhost:3000`。

## 本地运行

```bash
npm install
npm run dev
```

页面请求 `/api/search?query=关键词`，Vite 会将其代理为：

```text
http://localhost/search?query=关键词
```

如果 Java 服务使用其他端口，可以在 `front` 目录创建 `.env.local`：

```text
BACKEND_ORIGIN=http://localhost:8081
```

然后重新启动前端。

## 测试与构建

```bash
npm test
npm run build
npm run preview
```

每页固定展示 10 条数据。输入内容在浏览器中使用结巴搜索模式分词，分词结果会在 README 中以红色高亮显示。
