'use client';

import React from 'react';
import DashboardLayout from "@/components/DashboardLayout";
import { Card, Divider, Space, Typography, theme } from 'antd';
import { Shield, AlertCircle, CheckCircle2 } from '@/components/icons';
import PageHeader from "@/components/PageHeader";
import ReadingProgress from "@/components/ReadingProgress";

const { Title, Text, Paragraph } = Typography;

const SECTION_ICON_STYLE = { width: 24, height: 24 } as const;
const SECTION_TITLE_STYLE = { margin: 0, fontWeight: 600 } as const;
const SECTION_ANCHOR_STYLE = { width: '100%', scrollMarginTop: 16 } as const;
const TOC_LINKS = [
  { href: '#section-1', label: '1. Penerimaan Ketentuan' },
  { href: '#section-2', label: '2. Deskripsi Layanan' },
  { href: '#section-3', label: '3. Tanggung Jawab Pengguna' },
  { href: '#section-4', label: '4. Privasi dan Keamanan' },
  { href: '#section-5', label: '5. Batasan Tanggung Jawab' },
  { href: '#section-6', label: '6. Perubahan Ketentuan' },
];

export default function TermsPage() {
  const { token } = theme.useToken();
  const iconColor = token.colorPrimaryText;
  return (
    <DashboardLayout>
      <ReadingProgress />
      <Space orientation="vertical" size={24} style={{ width: '100%' }}>
        <PageHeader
          title="Syarat dan Ketentuan"
          subtitle="Versi 1.0 - Terakhir diperbarui: Januari 2026"
        />

        <Card style={{ borderRadius: 24 }}>
          <Space orientation="vertical" size={24} style={{ width: '100%' }}>
            <nav aria-label="Daftar isi" style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
              {TOC_LINKS.map((item) => (
                <a
                  key={item.href}
                  href={item.href}
                  className="payu-focus-ring"
                  style={{
                    fontSize: 13,
                    fontWeight: 500,
                    padding: '6px 12px',
                    borderRadius: 8,
                    border: '1px solid var(--ant-color-border-secondary)',
                    color: 'var(--ant-color-text)',
                  }}
                >
                  {item.label}
                </a>
              ))}
            </nav>
            <Space id="section-1" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <Shield style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>1. Penerimaan Ketentuan</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                Dengan mengakses dan menggunakan layanan PayU, Anda setuju untuk terikat oleh syarat dan ketentuan ini.
                Jika Anda tidak setuju dengan bagian manapun dari ketentuan ini, Anda tidak boleh menggunakan layanan kami.
              </Paragraph>
            </Space>

            <Space id="section-2" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <AlertCircle style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>2. Deskripsi Layanan</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                PayU menyediakan platform perbankan digital yang mencakup layanan manajemen rekening, transfer dana,
                pembayaran tagihan, dan layanan keuangan lainnya. Layanan ini disediakan sebagaimana adanya tanpa
                jaminan apapun.
              </Paragraph>
            </Space>

            <Space id="section-3" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <CheckCircle2 style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>3. Tanggung Jawab Pengguna</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                Pengguna bertanggung jawab untuk menjaga kerahasiaan kredensial akun dan semua aktivitas yang terjadi
                di bawah akun mereka. Pengguna juga setuju untuk memberikan informasi yang akurat dan terkini.
              </Paragraph>
            </Space>

            <Space id="section-4" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <Shield style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>4. Privasi dan Keamanan</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                Kami berkomitmen untuk melindungi privasi dan keamanan data pengguna sesuai dengan Kebijakan Privasi
                kami. Harap tinjau Kebijakan Privasi kami untuk informasi lebih lanjut.
              </Paragraph>
            </Space>

            <Space id="section-5" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <AlertCircle style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>5. Batasan Tanggung Jawab</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                PayU tidak bertanggung jawab atas kerugian langsung, tidak langsung, insidental, atau konsekuensial
                yang timbul dari penggunaan atau ketidakmampuan menggunakan layanan kami.
              </Paragraph>
            </Space>

            <Space id="section-6" orientation="vertical" size={12} style={SECTION_ANCHOR_STYLE}>
              <Space size={12}>
                <CheckCircle2 style={{ ...SECTION_ICON_STYLE, color: iconColor }} />
                <Title level={2} style={SECTION_TITLE_STYLE}>6. Perubahan Ketentuan</Title>
              </Space>
              <Paragraph type="secondary" style={{ margin: 0 }}>
                Kami berhak mengubah syarat dan ketentuan ini kapan saja dengan memberikan pemberitahuan kepada
                pengguna melalui aplikasi atau email. Penggunaan lanjutan layanan setelah perubahan dianggap
                sebagai penerimaan ketentuan yang diperbarui.
              </Paragraph>
            </Space>

            <Divider style={{ margin: '32px 0 0' }} />
            <Text type="secondary" style={{ textAlign: 'center', display: 'block' }}>
              Untuk pertanyaan lebih lanjut, hubungi tim dukungan kami di support@payu.fajjjar.my.id
            </Text>
          </Space>
        </Card>
      </Space>
    </DashboardLayout>
  );
}
