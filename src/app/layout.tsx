import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "My Banks | CommitWise",
  description:
    "Connect your Malaysian bank accounts to CommitWise and track every balance in one place.",
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en" className="h-full antialiased">
      <body className="min-h-full bg-[#F7F8FA] font-sans text-[#0A2540]">
        {children}
      </body>
    </html>
  );
}
