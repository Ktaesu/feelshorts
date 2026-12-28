import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "필쇼츠",
  description: "지금 기분에 맞는 쇼츠를 골라 보세요",
};

export const viewport: Viewport = { width: "device-width", initialScale: 1, themeColor: "#0e0e12" };

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ko">
      <body>{children}</body>
    </html>
  );
}
