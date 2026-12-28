import Link from "next/link";
import { ROLES } from "@/lib/roles";

export default function Home() {
  return (
    <main className="home">
      <h1>필쇼츠</h1>
      <p className="lead">지금 어떤 기분이 되고 싶으세요?</p>
      <nav className="roles" aria-label="감정 선택">
        {ROLES.map((r) => (
          <Link key={r.id} href={`/feed/${encodeURIComponent(r.id)}`} className="role-card">
            <span className="role-name">{r.id}</span>
            <span className="role-desc">{r.description}</span>
          </Link>
        ))}
      </nav>
    </main>
  );
}
