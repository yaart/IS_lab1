import { useEffect, useRef, useState } from 'react';
import {
  Box, Paper, Typography, Button, Alert, LinearProgress, Stack, Divider,
  Table, TableHead, TableRow, TableCell, TableBody, TableContainer, Chip
} from '@mui/material';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import DownloadIcon from '@mui/icons-material/Download';
import HistoryIcon from '@mui/icons-material/History';
import RefreshIcon from '@mui/icons-material/Refresh';
import { importFile, previewImportFile } from '../api';

function formatSize(bytes) {
  if (bytes === null || bytes === undefined) return '';
  if (bytes < 1024) return `${bytes} Б`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} КБ`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} МБ`;
}

function ImportErrorsTable({ errors, totalErrors }) {
  if (!Array.isArray(errors) || errors.length === 0) return null;
  return (
    <Box sx={{ mt: 1.5 }}>
      <TableContainer component={Paper} variant="outlined" sx={{ maxHeight: 380, overflowX: 'auto' }}>
        <Table size="small" stickyHeader>
          <TableHead>
            <TableRow>
              <TableCell sx={{ width: 90 }}>Строка</TableCell>
              <TableCell sx={{ width: 200 }}>Поле</TableCell>
              <TableCell>Сообщение</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {errors.map((item, index) => (
              <TableRow key={`${item.row}-${item.field}-${index}`}>
                <TableCell>{item.row > 0 ? item.row : '—'}</TableCell>
                <TableCell>{item.field || '—'}</TableCell>
                <TableCell>{item.message}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {totalErrors > errors.length && (
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1 }}>
          Показано {errors.length} из {totalErrors} ошибок.
        </Typography>
      )}
    </Box>
  );
}

function PreviewRowsTable({ rows, totalRows }) {
  if (!Array.isArray(rows) || rows.length === 0) return null;
  return (
    <Box sx={{ mt: 2 }}>
      <Typography variant="subtitle2" gutterBottom>
        Строки JSON {rows.length < totalRows ? `(показаны первые ${rows.length} из ${totalRows})` : `(${totalRows})`}
      </Typography>
      <TableContainer component={Paper} variant="outlined" sx={{ maxHeight: 420, overflowX: 'auto' }}>
        <Table size="small" stickyHeader sx={{ minWidth: 900 }}>
          <TableHead>
            <TableRow>
              <TableCell>Строка</TableCell>
              <TableCell>Имя</TableCell>
              <TableCell>Координаты</TableCell>
              <TableCell>Герой</TableCell>
              <TableCell>Зубочистка</TableCell>
              <TableCell>Машина</TableCell>
              <TableCell>Настроение</TableCell>
              <TableCell>Скорость</TableCell>
              <TableCell>Оружие</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((item) => (
              <TableRow key={item.row}>
                <TableCell>{item.row}</TableCell>
                <TableCell>{item.name}</TableCell>
                <TableCell>({item.x}; {item.y})</TableCell>
                <TableCell>{item.realHero ? 'Да' : 'Нет'}</TableCell>
                <TableCell>{item.hasToothpick ? 'Да' : 'Нет'}</TableCell>
                <TableCell>{item.carName || '—'}</TableCell>
                <TableCell>{item.mood || '—'}</TableCell>
                <TableCell>{item.impactSpeed}</TableCell>
                <TableCell>{item.weaponType}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}

export default function ImportTab({ onOpenHistory }) {
  const inputRef = useRef(null);
  const [file, setFile] = useState(null);
  const [dragging, setDragging] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [result, setResult] = useState(null);

  const [preview, setPreview] = useState(null);
  const [previewError, setPreviewError] = useState(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [previewNonce, setPreviewNonce] = useState(0);

  const chooseFile = (selected) => {
    if (!selected) return;
    setFile(selected);
    setResult(null);
    setPreview(null);
    setPreviewError(null);
  };

  const clearFile = () => {
    setFile(null);
    setResult(null);
    setPreview(null);
    setPreviewError(null);
    if (inputRef.current) inputRef.current.value = '';
  };

  useEffect(() => {
    if (!file) {
      setPreview(null);
      setPreviewError(null);
      setPreviewLoading(false);
      return undefined;
    }
    let cancelled = false;
    setPreviewLoading(true);
    setPreview(null);
    setPreviewError(null);
    previewImportFile(file)
      .then((data) => { if (!cancelled) setPreview(data); })
      .catch((ex) => { if (!cancelled) setPreviewError(ex); })
      .finally(() => { if (!cancelled) setPreviewLoading(false); });
    return () => { cancelled = true; };
  }, [file, previewNonce]);

  const onDrop = (event) => {
    event.preventDefault();
    setDragging(false);
    const dropped = event.dataTransfer.files && event.dataTransfer.files[0];
    if (dropped) chooseFile(dropped);
  };

  const upload = async () => {
    if (!file || uploading || previewLoading || !preview?.valid) return;
    setUploading(true);
    setResult(null);
    try {
      const response = await importFile(file);
      setResult({ kind: 'success', response });
    } catch (ex) {
      setResult({ kind: 'error', error: ex });
    } finally {
      setUploading(false);
    }
  };

  const error = result?.kind === 'error' ? result.error : null;
  const success = result?.kind === 'success' ? result.response : null;
  const previewBlocksImport = !previewLoading && (!preview || !preview.valid);

  return (
    <Box sx={{ display: 'grid', gap: 2 }}>
      <Paper sx={{ p: { xs: 2, sm: 3 } }}>
        <Box sx={{ display: 'flex', alignItems: 'flex-start', gap: 2, flexWrap: 'wrap' }}>
          <Box sx={{ flexGrow: 1, minWidth: 220 }}>
            <Typography variant="h6">Импорт HumanBeing из JSON</Typography>
            <Typography variant="body2" color="text.secondary">
              Файл до 10 МБ, UTF-8, только JSON. Перед импортом файл проверяется на сервере.
            </Typography>
          </Box>
          <Button
            variant="outlined"
            startIcon={<DownloadIcon />}
            href="/samples/import-example.json"
            download
            size="small"
          >
            Скачать пример
          </Button>
        </Box>

        <Box
          onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
          onDragLeave={() => setDragging(false)}
          onDrop={onDrop}
          sx={{
            mt: 2.5,
            p: { xs: 2, sm: 3 },
            border: '2px dashed',
            borderColor: dragging ? 'primary.main' : 'divider',
            borderRadius: 2,
            bgcolor: dragging ? 'action.hover' : 'background.default',
            textAlign: 'center',
            transition: 'all 0.15s',
          }}
        >
          <UploadFileIcon color="primary" sx={{ fontSize: 40 }} />
          <Typography sx={{ mt: 1 }}>
            Перетащите JSON-файл сюда или выберите его вручную
          </Typography>
          <input
            ref={inputRef}
            type="file"
            accept=".json,application/json"
            hidden
            onChange={(e) => chooseFile(e.target.files?.[0])}
          />
          <Stack direction="row" spacing={1} justifyContent="center" sx={{ mt: 1.5, flexWrap: 'wrap', useFlexGap: true }}>
            <Button variant="outlined" onClick={() => inputRef.current?.click()}>
              Выбрать файл
            </Button>
            {file && (
              <Button color="inherit" onClick={clearFile}>
                Убрать
              </Button>
            )}
          </Stack>
          {file && (
            <Typography variant="body2" sx={{ mt: 1.5, wordBreak: 'break-word' }}>
              <strong>{file.name}</strong> · {formatSize(file.size)}
            </Typography>
          )}
        </Box>

        <Box sx={{ mt: 2, display: 'flex', alignItems: 'center', gap: 2, flexWrap: 'wrap' }}>
          <Button
            variant="contained"
            onClick={upload}
            disabled={!file || uploading || previewLoading || previewBlocksImport}
            startIcon={<UploadFileIcon />}
          >
            {uploading ? 'Импорт…' : 'Импортировать'}
          </Button>
          {uploading && <LinearProgress sx={{ flexGrow: 1, minWidth: 120 }} />}
          {file && !previewLoading && previewBlocksImport && (
            <Typography variant="caption" color="text.secondary">
              Импорт станет доступен после успешной проверки файла.
            </Typography>
          )}
        </Box>

        {success && (
          <Alert severity={success.status === 'PENDING_STORAGE' ? 'warning' : 'success'} sx={{ mt: 2 }}
            action={onOpenHistory ? (
              <Button color="inherit" size="small" startIcon={<HistoryIcon />} onClick={onOpenHistory}>
                В историю
              </Button>
            ) : undefined}>
            Добавлено {success.addedCount} объектов. Импорт #{success.importId} зафиксирован в БД.
            {success.status === 'PENDING_STORAGE'
              ? ' Архивная копия файла пока остаётся в локальном spool и будет выгружена в MinIO автоматически.'
              : ' Архивная копия файла выгружена в хранилище.'}
          </Alert>
        )}

        {error && (
          <Box sx={{ mt: 2 }}>
            <Alert severity="error">
              <Typography fontWeight={600}>{error.message || 'Ошибка импорта'}</Typography>
              <Typography variant="body2">Ни один объект из файла не добавлен.</Typography>
            </Alert>
            <ImportErrorsTable errors={error.errors} totalErrors={error.totalErrors} />
          </Box>
        )}
      </Paper>

      {file && (
        <Paper sx={{ p: { xs: 2, sm: 3 } }}>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1.5, flexWrap: 'wrap' }}>
            <Typography variant="h6" sx={{ flexGrow: 1 }}>Предпросмотр JSON</Typography>
            {!previewLoading && (
              <Button
                size="small"
                startIcon={<RefreshIcon />}
                onClick={() => setPreviewNonce((n) => n + 1)}
                disabled={uploading}
              >
                Проверить снова
              </Button>
            )}
          </Box>

          {previewLoading && (
            <Box sx={{ display: 'grid', gap: 1 }}>
              <LinearProgress />
              <Typography variant="body2" color="text.secondary">
                Проверяем JSON и данные перед импортом…
              </Typography>
            </Box>
          )}

          {!previewLoading && previewError && (
            <Alert severity="error">
              <Typography fontWeight={600}>Не удалось проверить файл</Typography>
              <Typography variant="body2">
                {previewError.message || 'Ошибка проверки файла'}
              </Typography>
            </Alert>
          )}

          {!previewLoading && preview && (
            <Box>
              <Alert severity={preview.valid ? 'success' : 'error'}>
                <Typography fontWeight={600}>
                  {preview.valid ? 'JSON корректен' : 'JSON не прошёл проверку'}
                </Typography>
                {preview.valid ? (
                  <Typography variant="body2">
                    Всего строк: {preview.totalRows}. Будет добавлено объектов: {preview.addedCount}.
                    {preview.rows?.length < preview.totalRows
                      ? ` В таблице ниже показаны первые ${preview.rows.length} строк.`
                      : ''}
                  </Typography>
                ) : (
                  <>
                    <Typography variant="body2">
                      {preview.message || `Обнаружено ошибок: ${preview.totalErrors}.`}
                    </Typography>
                    {preview.totalRows > 0 && (
                      <Typography variant="body2">
                        Корректных строк: {preview.validRows} из {preview.totalRows}.
                        Импорт недоступен, пока ошибки не исправлены.
                      </Typography>
                    )}
                  </>
                )}
              </Alert>

              <ImportErrorsTable errors={preview.errors} totalErrors={preview.totalErrors} />
              <PreviewRowsTable rows={preview.rows} totalRows={preview.totalRows} />
            </Box>
          )}
        </Paper>
      )}

      <Paper sx={{ p: 3, display: { xs: 'none', md: 'block' } }}>
        <Typography variant="h6" gutterBottom>Краткая памятка по формату</Typography>
        <Divider sx={{ mb: 1.5 }} />
        <Typography component="div" variant="body2">
          <ul style={{ margin: 0, paddingLeft: 20 }}>
            <li>Корневой объект: <code>{'{ "humans": [ ... ] }'}</code>, от 1 до 10 000 записей.</li>
            <li><code>name</code> — непустая строка, уникальная без учёта регистра и крайних пробелов.</li>
            <li><code>coordinates</code> — объект <code>{'{ "x": число, "y": число }'}</code>: x ≤ 256, y &gt; -533, до 2 знаков после запятой.</li>
            <li><code>realHero</code>, <code>hasToothpick</code> — обязательные boolean.</li>
            <li><code>impactSpeed</code> — обязательное число ≤ 738, до 2 знаков после запятой.</li>
            <li><code>weaponType</code> — обязательный: PISTOL, KNIFE, BAT.</li>
            <li><code>mood</code> — необязательный: SADNESS, APATHY, CALM, FRENZY.</li>
            <li><code>car</code> — необязательный объект <code>{'{ "name": "Lada Kalina" }'}</code>; машины с одинаковым именем переиспользуются.</li>
            <li><code>id</code> и <code>creationDate</code> в файле запрещены, неизвестные поля отклоняются.</li>
            <li>Импорт атомарный: при любой ошибке не сохраняется ни один объект.</li>
          </ul>
        </Typography>
        <Box sx={{ mt: 1.5 }}>
          <Chip size="small" label="JSON UTF-8" color="primary" variant="outlined" />
          <Chip size="small" label="до 10 МБ" sx={{ ml: 1 }} variant="outlined" />
          <Chip size="small" label="all-or-nothing" sx={{ ml: 1 }} variant="outlined" />
        </Box>
      </Paper>
    </Box>
  );
}
