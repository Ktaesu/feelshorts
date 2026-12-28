import { notFound } from "next/navigation";
import { Feed } from "@/components/Feed";
import { isRole } from "@/lib/roles";

export default async function FeedPage({ params }: { params: Promise<{ role: string }> }) {
  const { role } = await params;
  const decoded = decodeURIComponent(role);
  if (!isRole(decoded)) notFound();
  return <Feed role={decoded} />;
}
