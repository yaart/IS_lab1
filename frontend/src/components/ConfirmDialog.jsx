import { Dialog, DialogTitle, DialogContent, DialogContentText, DialogActions, Button, Alert } from '@mui/material';

export default function ConfirmDialog({ open, title, text, warning, onConfirm, onCancel }) {
  return (
    <Dialog open={open} onClose={onCancel} maxWidth="xs" fullWidth>
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        <DialogContentText>{text}</DialogContentText>
        {warning && (
          <Alert severity="warning" sx={{ mt: 2 }}>{warning}</Alert>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onCancel}>Отмена</Button>
        <Button variant="contained" color={warning ? 'warning' : 'primary'} onClick={onConfirm}>Подтвердить</Button>
      </DialogActions>
    </Dialog>
  );
}
