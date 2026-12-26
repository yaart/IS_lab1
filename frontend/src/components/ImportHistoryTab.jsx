import { useState, useEffect, useCallback } from 'react';
import {
  Box, Paper, Typography, Chip, Button, Snackbar, Alert, Dialog, DialogTitle,
  DialogContent, DialogActions, Table, TableHead, TableRow, TableCell, TableBody,
  TableContainer, Divider, CircularProgress, IconButton, Tooltip
} from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';
import DownloadIcon from '@mui/icons-material/Download';
import { DataGrid } from '@mui/x-data-grid';
import { fetchImport, fetchImportHistory, downloadImportFile } from '../api';

const STATUS = {
  IN_PROGRESS: { label: 'В процессе', color: 'info' },
  SUCCESS: { label: 'Успешно', color: 'success' },
  FAILED: { label: 'Ошибка', color: 'error' },
  PENDING_STORAGE: { label: 'Ожидает выгрузки', color: 'warning' },
};

const STORAGE_STATUS = {
  NONE: '—',
  PENDING: 'В очереди на выгрузку (spool)',
  STORED: 'Выгружен в MinIO',
  ABORTED: 'Отброшен (откат)',
};

function formatDate(value) {
  return value ? new Date(value).toLocaleString('ru-RU') : '—';
}

export default function ImportHistoryTab() {
  const [rows, setRows] = useState([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(10);
  const [loading, setLoading] = useState(false);
  const [snack, setSnack] = useState(null);
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await fetchImportHistory({ page, pageSize });
      setRows(data.content || []);
      setTotal(data.totalElements || 0);
    } catch (ex) {
      setSnack({ severity: 'error', text: ex.message || 'Ошибка загрузки истории импорта' });
    } finally {
      setLoading(false);
    }
  }, [page, pageSize]);

  useEffect(() => { load(); }, [load]);

  const openDetail = async (row) => {
    setDetailLoading(true);
    try {
      setDetail(await fetchImport(row.id));
    } catch (ex) {
      setSnack({ severity: 'error', text: ex.message || 'Не удалось загрузить операцию' });
    } finally {
      setDetailLoading(false);
    }
  };

  const handleDownload = async (row) => {
    try {
      await downloadImportFile(row.id, row.fileName);
    } catch (ex) {
      setSnack({ severity: 'error', text: ex.message || 'Не удалось скачать файл' });
    }
  };

  const columns = [
    { field: 'id', headerName: 'ID', width: 80, type: 'number' },
    {
      field: 'status', headerName: 'Статус', width: 130, sortable: false,
      renderCell: (p) => {
        const s = STATUS[p.value] || { label: p.value, color: 'default' };
        return <Chip size="small" label={s.label} color={s.color} />;
      }
    },
    { field: 'username', headerName: 'Пользователь', width: 140, sortable: false },
    {
      field: 'addedCount', headerName: 'Добавлено', width: 110, sortable: false,
      valueGetter: (_, row) => (row.status === 'SUCCESS' || row.status === 'PENDING_STORAGE') ? row.addedCount : '—'
    },
    {
      field: 'createdAt', headerName: 'Дата', width: 180, sortable: false,
      valueGetter: (_, row) => formatDate(row.createdAt)
    },
    { field: 'fileName', headerName: 'Файл', width: 200, sortable: false },
    {
      field: 'errorMessage', headerName: 'Ошибка', flex: 1, minWidth: 240, sortable: false,
      valueGetter: (_, row) => row.errorMessage || '—'
    },
    {
      field: 'file', headerName: 'Файл', width: 110, sortable: false, filterable: false,
      renderCell: (p) => (
        p.row.fileAvailable ? (
          <Tooltip title="Скачать архивную копию файла">
            <IconButton size="small" onClick={(e) => { e.stopPropagation(); handleDownload(p.row); }}>
              <DownloadIcon fontSize="small" />
            </IconButton>
          </Tooltip>
        ) : null
      )
    },
  ];

  return (
    <Box>
      <Paper sx={{ p: 2 }}>
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1.5 }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>История импорта</Typography>
          <Button startIcon={<RefreshIcon />} onClick={load} disabled={loading}>Обновить</Button>
        </Box>
        <DataGrid
          rows={rows}
          columns={columns}
          loading={loading}
          paginationModel={{ page, pageSize }}
          onPaginationModelChange={(model) => { setPage(model.page); setPageSize(model.pageSize); }}
          pageSizeOptions={[5, 10, 20, 50]}
          rowCount={total}
          paginationMode="server"
          autoHeight
          disableRowSelectionOnClick
          onRowClick={(p) => openDetail(p.row)}
          sx={{ bgcolor: 'white', '& .MuiDataGrid-row': { cursor: 'pointer' } }}
        />
      </Paper>

      <Dialog open={!!detail || detailLoading} onClose={() => setDetail(null)} maxWidth="md" fullWidth>
        <DialogTitle>Операция импорта #{detail?.id ?? ''}</DialogTitle>
        <DialogContent dividers>
          {detailLoading && <Box sx={{ display: 'flex', justifyContent: 'center', p: 3 }}><CircularProgress /></Box>}
          {detail && (
            <Box>
              <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 1.5 }}>
                <Typography><strong>Статус:</strong> {STATUS[detail.status]?.label || detail.status}</Typography>
                <Typography><strong>Пользователь:</strong> {detail.username}</Typography>
                <Typography><strong>Добавлено:</strong> {(detail.status === 'SUCCESS' || detail.status === 'PENDING_STORAGE') ? detail.addedCount : '—'}</Typography>
                <Typography><strong>Создана:</strong> {formatDate(detail.createdAt)}</Typography>
                <Typography><strong>Завершена:</strong> {formatDate(detail.finishedAt)}</Typography>
                <Typography><strong>Файл:</strong> {detail.fileName || '—'}</Typography>
                <Typography><strong>Хранилище файла:</strong> {STORAGE_STATUS[detail.storageStatus] || '—'}</Typography>
              </Box>
              {detail.errorMessage && (
                <Alert severity={detail.status === 'FAILED' ? 'error' : 'info'} sx={{ mt: 2 }}>
                  {detail.errorMessage}
                </Alert>
              )}
              {detail.status === 'FAILED' && (
                <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                  Ни один объект из этого файла не был добавлен.
                </Typography>
              )}
              {Array.isArray(detail.errors) && detail.errors.length > 0 && (
                <>
                  <Divider sx={{ my: 2 }} />
                  <Typography variant="subtitle1" gutterBottom>Ошибки</Typography>
                  <TableContainer sx={{ maxHeight: 360 }}>
                    <Table size="small" stickyHeader>
                      <TableHead>
                        <TableRow>
                          <TableCell sx={{ width: 90 }}>Строка</TableCell>
                          <TableCell sx={{ width: 200 }}>Поле</TableCell>
                          <TableCell>Сообщение</TableCell>
                        </TableRow>
                      </TableHead>
                      <TableBody>
                        {detail.errors.map((item, index) => (
                          <TableRow key={`${item.row}-${item.field}-${index}`}>
                            <TableCell>{item.row > 0 ? item.row : '—'}</TableCell>
                            <TableCell>{item.field || '—'}</TableCell>
                            <TableCell>{item.message}</TableCell>
                          </TableRow>
                        ))}
                      </TableBody>
                    </Table>
                  </TableContainer>
                  {detail.totalErrors > detail.errors.length && (
                    <Typography variant="caption" color="text.secondary">
                      Показано {detail.errors.length} из {detail.totalErrors} ошибок.
                    </Typography>
                  )}
                </>
              )}
            </Box>
          )}
        </DialogContent>
        <DialogActions>
          {detail?.fileAvailable && (
            <Button startIcon={<DownloadIcon />} onClick={() => handleDownload(detail)}>
              Скачать файл
            </Button>
          )}
          <Button onClick={() => setDetail(null)}>Закрыть</Button>
        </DialogActions>
      </Dialog>

      <Snackbar open={!!snack} autoHideDuration={5000} onClose={() => setSnack(null)}>
        {snack ? <Alert severity={snack.severity} onClose={() => setSnack(null)}>{snack.text}</Alert> : undefined}
      </Snackbar>
    </Box>
  );
}
