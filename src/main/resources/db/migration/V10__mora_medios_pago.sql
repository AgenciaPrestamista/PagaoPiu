-- ── V10: Mora diaria, pagos parciales (abonos) y medios de pago ──

-- Cuota: lo amortizado y la mora devengada/pagada
ALTER TABLE cuota
    ADD COLUMN monto_pagado NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN mora_devengada NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN mora_pagada NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN mora_calculada_hasta DATE,
    ADD COLUMN fecha_pago_total DATE;

-- Cuotas ya pagadas: quedan totalmente amortizadas en la fecha de su pago
UPDATE cuota c
SET monto_pagado = c.monto,
    fecha_pago_total = p.fecha_pago
FROM pago p
WHERE c.pago_id = p.id AND c.estado = 'PAGADA';

UPDATE cuota SET monto_pagado = monto WHERE estado = 'PAGADA' AND monto_pagado = 0;

-- Las cuotas vencidas antes de esta versión empiezan a devengar mora desde hoy (no retroactiva)
UPDATE cuota SET mora_calculada_hasta = (now() AT TIME ZONE 'America/Lima')::date
WHERE estado = 'PENDIENTE' AND fecha_vencimiento < (now() AT TIME ZONE 'America/Lima')::date;

ALTER TABLE cuota ADD CONSTRAINT cuota_montos_check
    CHECK (monto_pagado >= 0 AND monto_pagado <= monto AND mora_pagada >= 0 AND mora_pagada <= mora_devengada);

-- Préstamo: congelamiento de mora tras un abono (hasta fin del mes del abono)
ALTER TABLE prestamo ADD COLUMN mora_suspendida_hasta DATE;

-- Pago: medio de pago, número de operación y parte aplicada a mora
ALTER TABLE pago
    ADD COLUMN medio_pago VARCHAR(20) NOT NULL DEFAULT 'EFECTIVO'
        CHECK (medio_pago IN ('EFECTIVO', 'YAPE', 'TRANSFERENCIA')),
    ADD COLUMN numero_operacion VARCHAR(50),
    ADD COLUMN monto_mora NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN saldo_restante NUMERIC(12, 2);

ALTER TABLE pago ADD CONSTRAINT pago_numero_operacion_check
    CHECK (medio_pago = 'EFECTIVO' OR numero_operacion IS NOT NULL);

ALTER TABLE pago DROP CONSTRAINT IF EXISTS pago_tipo_check;
ALTER TABLE pago ADD CONSTRAINT pago_tipo_check
    CHECK (tipo IN ('CUOTA', 'CANCELACION_ANTICIPADA', 'ABONO_PARCIAL'));

-- Detalle de aplicación de cada pago a las cuotas (un pago puede cubrir varias, una cuota varios pagos)
CREATE TABLE pago_detalle (
    id BIGSERIAL PRIMARY KEY,
    pago_id BIGINT NOT NULL REFERENCES pago(id),
    cuota_id BIGINT NOT NULL REFERENCES cuota(id),
    monto_capital NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    monto_interes NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    monto_mora NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    CONSTRAINT pago_detalle_montos_check CHECK (monto_capital >= 0 AND monto_interes >= 0 AND monto_mora >= 0)
);

CREATE INDEX idx_pago_detalle_pago ON pago_detalle(pago_id);
CREATE INDEX idx_pago_detalle_cuota ON pago_detalle(cuota_id);

-- Historial: cada cuota ya pagada queda vinculada a su pago
INSERT INTO pago_detalle (pago_id, cuota_id, monto_capital, monto_interes, monto_mora)
SELECT c.pago_id, c.id, c.capital, c.interes, 0.00 FROM cuota c WHERE c.pago_id IS NOT NULL;

-- Cartera por sucursal
CREATE INDEX IF NOT EXISTS idx_prestamo_sucursal_estado ON prestamo(sucursal_id, estado);
CREATE INDEX IF NOT EXISTS idx_cuota_prestamo_vencimiento ON cuota(prestamo_id, fecha_vencimiento);
