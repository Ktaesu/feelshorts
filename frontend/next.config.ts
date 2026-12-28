import type { NextConfig } from "next";

// 브라우저는 백엔드를 직접 부르지 않는다. /api/* 를 서버에서 BACKEND_URL 로 넘긴다 (CORS 불필요).
const backendUrl = (process.env.BACKEND_URL ?? "http://localhost:8081").replace(/\/+$/, "");

const nextConfig: NextConfig = {
  agentRules: false, // dev 서버가 AGENTS.md 를 만들지 않게 한다
  experimental: { agentUpgrade: false },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default nextConfig;
