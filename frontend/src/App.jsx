import { useState, useEffect } from 'react';
import { Box, AppBar, Toolbar, Typography, Chip, Container, Tabs, Tab, Snackbar, Alert } from '@mui/material';
import { connect, onSpecialOperation } from './websocket';
import HumansTable from './components/HumansTable';
import SpecialOps from './components/SpecialOps';

export default function App() {
  const [tab, setTab] = useState(0);
  const [notice, setNotice] = useState(null);

  useEffect(() => {
    connect();
    return onSpecialOperation((event) => {
      if (!event) return;
      const ids = Array.isArray(event.ids) ? event.ids : [];
      const shown = ids.slice(0, 10);
      const suffix = ids.length > shown.length ? ', …' : '';
      const list = shown.length ? ` (#${shown.join(', #')}${suffix})` : '';
      if (event.action === 'DELETE_WITHOUT_TOOTHPICK') {
        setNotice({
          severity: 'warning',
          text: `Специальная операция выполнена: удалено героев без зубочисток — ${ids.length}${list}`,
        });
      } else if (event.action === 'TRANSFER_TO_LADA') {
        setNotice({
          severity: 'info',
          text: `Специальная операция выполнена: пересажено на Lada Kalina — ${ids.length}${list}`,
        });
      } else {
        setNotice({ severity: 'info', text: 'Специальная операция выполнена' });
      }
    });
  }, []);

  return (
    <Box sx={{ minHeight: '100vh' }}>
      <AppBar position="sticky">
        <Toolbar sx={{ gap: 1 }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>IS-Lab1</Typography>
        </Toolbar>
        <Tabs
          value={tab}
          onChange={(_, v) => setTab(v)}
          textColor="inherit"
          indicatorColor="secondary"
          sx={{ px: 2 }}
        >
          <Tab label="Таблица объектов" />
          <Tab label="Специальные операции" />
        </Tabs>
      </AppBar>
      <Container maxWidth="xl" sx={{ py: 3 }}>
        {tab === 0 && <HumansTable />}
        {tab === 1 && <SpecialOps />}
      </Container>
      <Snackbar open={!!notice} autoHideDuration={6000} onClose={() => setNotice(null)}
        anchorOrigin={{ vertical: 'top', horizontal: 'center' }}>
        {notice ? (
          <Alert severity={notice.severity} onClose={() => setNotice(null)} sx={{ width: '100%' }}>
            {notice.text}
          </Alert>
        ) : undefined}
      </Snackbar>
    </Box>
  );
}