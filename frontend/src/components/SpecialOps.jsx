import ConfirmDialog from './ConfirmDialog';
import { useState, useEffect } from 'react';
import {
  Card, CardContent, CardHeader, Typography, TextField, MenuItem,
  Button, Grid, Alert, Box
} from '@mui/material';
import {
  countByImpactSpeedEqual, countByImpactSpeedGreater,
  countByWeaponTypeLess, deleteHeroesWithoutToothpick, transferToLada,
  previewDeleteToothpick, previewTransferLada
} from '../api';
import { sanitizeDecimal, parseDecimal } from '../decimal';
import { onEditingChange, getClientId } from '../websocket';

export default function SpecialOps({ onRefresh }) {
  const [op1val, setOp1val] = useState('');
  const [op2val, setOp2val] = useState('PISTOL');
  const [op3val, setOp3val] = useState('');
  const [res1, setRes1] = useState(null);
  const [res2, setRes2] = useState(null);
  const [res3, setRes3] = useState(null);
  const [res4, setRes4] = useState(null);
  const [res5, setRes5] = useState(null);
  const [opError, setOpError] = useState(null);

  const [pending, setPending] = useState(null);
  const [editingById, setEditingById] = useState({});

  const result = (r, prefix) => {
    if (!r) return null;
    const count = r.count ?? r.deletedCount ?? r.transferredCount;
    const items = r.items && r.items.length > 0 ? ` — ${r.items.join(', ')}` : '';
    return `${prefix}: ${count}${items}`;
  };

  useEffect(() => {
    if (!pending) return;
    const ids = new Set(pending.items.map(it => it.id));
    return onEditingChange((event) => {
      if (event && ids.has(event.id) && Array.isArray(event.editors)) {
        setEditingById(prev => ({ ...prev, [event.id]: event.editors }));
      }
    });
  }, [pending]);

  const openPending = (action, title, list) => {
    const items = (Array.isArray(list) ? list : []).map(h => ({
      id: h.id,
      name: h.name,
      editors: Array.isArray(h.editors) ? h.editors : [],
    }));
    const map = {};
    items.forEach(it => { map[it.id] = it.editors; });
    setEditingById(map);
    setPending({ action, title, items });
  };

  const isOthersEditing = (id) => {
    const editors = editingById[id] || [];
    return editors.some(c => c !== getClientId());
  };

  const conflictItems = pending ? pending.items.filter(it => isOthersEditing(it.id)) : [];
  const conflictWarning = conflictItems.length > 0
    ? `Внимание! Сейчас другими пользователями редактируются: ${conflictItems
        .map(it => `#${it.id} (${it.name})`).join(', ')}. `
      + 'После выполнения операции их несохранённые изменения будут потеряны — они получат уведомление.'
    : '';

  const itemsText = (items) => items.length > 0
    ? items.map(h => `#${h.id} (${h.name})`).join(', ')
    : 'нет объектов';

  const confirmText = pending
    ? (pending.action === 'delHeroes'
        ? `Удалить следующих героев без зубочисток (${pending.items.length}): ${itemsText(pending.items)}?`
        : `Пересадить следующих героев без машины на Lada Kalina (${pending.items.length}): ${itemsText(pending.items)}?`)
    : '';

  const execConfirm = async () => {
    const action = pending?.action;
    setPending(null);
    if (!action) return;
    setOpError(null);
    try {
      if (action === 'delHeroes') {
        const r = await deleteHeroesWithoutToothpick();
        setRes4(r);
        if (onRefresh) onRefresh();
      }
      if (action === 'lada') {
        const r = await transferToLada();
        setRes5(r);
        if (onRefresh) onRefresh();
      }
    } catch (e) {
      setOpError(e?.message || 'Не удалось выполнить специальную операцию');
    }
  };

  return (
    <Box>
      {opError && (
        <Alert severity="error" sx={{ mb: 2 }} onClose={() => setOpError(null)}>{opError}</Alert>
      )}
      <Grid container spacing={3}>
        <Grid item xs={12} md={6}>
          <Card>
            <CardHeader title="1. Количество с impactSpeed =" subheader="Точное совпадение" />
            <CardContent>
              <Box sx={{ display: 'flex', gap: 1, mb: 1 }}>
                <TextField size="small" inputProps={{ inputMode: 'decimal' }} label="impactSpeed" value={op1val}
                  onChange={e => setOp1val(sanitizeDecimal(e.target.value, { integer: 3, fraction: 2 }))} />
                <Button variant="contained" onClick={async () => {
                  const r = await countByImpactSpeedEqual(parseDecimal(op1val));
                  setRes1(r);
                }}>Посчитать</Button>
              </Box>
              {res1 && <Alert severity="info">{result(res1, 'Количество')}</Alert>}
            </CardContent>
          </Card>
        </Grid>

        <Grid item xs={12} md={6}>
          <Card>
            <CardHeader title="2. Количество с weaponType меньше" />
            <CardContent>
              <Box sx={{ display: 'flex', gap: 1, mb: 1 }}>
                <TextField size="small" select label="Weapon Type" value={op2val}
                  onChange={e => setOp2val(e.target.value)}>
                  {['PISTOL','KNIFE','BAT'].map(w => <MenuItem key={w} value={w}>{w}</MenuItem>)}
                </TextField>
                <Button variant="contained" onClick={async () => {
                  const r = await countByWeaponTypeLess(op2val);
                  setRes2(r);
                }}>Посчитать</Button>
              </Box>
              {res2 !== null && <Alert severity="info">{result(res2, 'Количество')}</Alert>}
            </CardContent>
          </Card>
        </Grid>

        <Grid item xs={12} md={6}>
          <Card>
            <CardHeader title="3. Количество с impactSpeed >" />
            <CardContent>
              <Box sx={{ display: 'flex', gap: 1, mb: 1 }}>
                <TextField size="small" inputProps={{ inputMode: 'decimal' }} label="impactSpeed" value={op3val}
                  onChange={e => setOp3val(sanitizeDecimal(e.target.value, { integer: 3, fraction: 2 }))} />
                <Button variant="contained" onClick={async () => {
                  const r = await countByImpactSpeedGreater(parseDecimal(op3val));
                  setRes3(r);
                }}>Посчитать</Button>
              </Box>
              {res3 !== null && <Alert severity="info">{result(res3, 'Количество')}</Alert>}
            </CardContent>
          </Card>
        </Grid>

        <Grid item xs={12} md={6}>
          <Card sx={{ borderTop: '3px solid #d32f2f' }}>
            <CardHeader title="4. Удалить героев без зубочисток"
              titleTypographyProps={{ color: 'error' }} />
            <CardContent>
              <Button variant="contained" color="error" onClick={async () => {
                const list = await previewDeleteToothpick();
                openPending('delHeroes', 'Удаление героев', list);
              }}>Удалить</Button>
              {res4 !== null && <Alert severity="warning" sx={{ mt: 1 }}>
                {result(res4, 'Удалено')}
              </Alert>}
            </CardContent>
          </Card>
        </Grid>

        <Grid item xs={12} md={6}>
          <Card sx={{ borderTop: '3px solid #ed6c02' }}>
            <CardHeader title="5. Пересадить героев без машины на Lada Kalina"
              titleTypographyProps={{ color: 'warning.main' }} />
            <CardContent>
              <Button variant="contained" color="warning" onClick={async () => {
                const list = await previewTransferLada();
                openPending('lada', 'Пересадка', list);
              }}>Пересадить</Button>
              {res5 !== null && <Alert severity="success" sx={{ mt: 1 }}>
                {result(res5, 'Пересажено')}
              </Alert>}
            </CardContent>
          </Card>
        </Grid>
      </Grid>
      <ConfirmDialog open={!!pending} title={pending?.title || ''} text={confirmText}
        warning={conflictWarning} onConfirm={execConfirm} onCancel={() => setPending(null)} />
    </Box>
  );
}
