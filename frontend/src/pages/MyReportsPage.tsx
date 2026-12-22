import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, FilePlus2 } from 'lucide-react';
import { reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { Page, ReportSummary } from '../types/api';
import { badgeForReportStatus, formatDay, reportStatusLabel, reportTypeLabel } from '../utils/format';
import { EmptyState, ErrorBox, PageHeader, Pagination, Spinner } from '../components/ui';

export default function MyReportsPage() {
  const [data, setData] = useState<Page<ReportSummary> | null>(null);
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    reportApi.my(page).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [page]);

  return (
    <div className="animate-rise">
      <PageHeader eyebrow="İlanlarım" title="İlanlarınız" description="İncelemede bekleyen, yayında olan ve kapatılmış ilanlarınızı yönetin."
        action={<Link to="/panel/ilan/yeni" className="btn-primary"><FilePlus2 className="h-4 w-4" />Yeni İlan</Link>} />
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? (
        <EmptyState title="Henüz ilanınız yok" action={<Link to="/panel/ilan/yeni" className="btn-primary">İlk ilanınızı oluşturun</Link>} />
      ) : (
        <div className="space-y-3">
          {data.content.map((r) => (
            <Link key={r.id} to={`/panel/ilanlarim/${r.id}`} className="card flex flex-col gap-3 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
              <div>
                <div className="mb-1 flex flex-wrap items-center gap-2">
                  <span className="badge bg-ink-100 text-ink-600">{reportTypeLabel(r.type)}</span>
                  <span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
                </div>
                <h3 className="font-display text-lg font-semibold">{r.title}</h3>
                <p className="text-xs text-ink-400">{r.categoryName} · {r.location} · {formatDay(r.incidentAt)}</p>
              </div>
              <span className="text-sm font-semibold text-brand-700">Detay <ArrowRight className="inline h-3.5 w-3.5" /></span>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}
