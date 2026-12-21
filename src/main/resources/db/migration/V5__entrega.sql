-- Fatia 5: entrega. pedido.entregador_id já existe (V3) e passa a ser mapeado.
ALTER TABLE pedido ADD COLUMN reservado_em TIMESTAMPTZ;

-- usado pelo job que devolve à lista a reserva não retirada
CREATE INDEX ix_pedido_status_reservado_em ON pedido (status, reservado_em);
