import React, { useEffect, useId, useState } from 'react';
import { bankMatches, getFallbackBanks, loadBanks, type Bank } from './banks';

interface BankSelectorProps {
  bankCode: string;
  onChange: (bankCode: string) => void;
  label: string;
  required?: boolean;
}

const BankSelector = ({ bankCode, onChange, label, required = false }: BankSelectorProps) => {
  const id = useId();
  const [banks, setBanks] = useState<Bank[]>(getFallbackBanks);
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const matches = banks.filter(bank => bankMatches(bank, query)).slice(0, 8);

  useEffect(() => {
    let mounted = true;
    loadBanks()
      .then(result => {
        if (mounted) setBanks(result);
      })
      .catch(() => {});
    return () => {
      mounted = false;
    };
  }, []);

  const select = (bank: Bank) => {
    setQuery(bank.shortName);
    onChange(bank.code);
    setOpen(false);
    setActive(0);
  };

  const onKeyDown = (event: React.KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Escape') {
      setOpen(false);
      return;
    }
    if (!open || matches.length === 0) return;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setActive(index => (index + 1) % matches.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setActive(index => (index - 1 + matches.length) % matches.length);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      select(matches[Math.min(active, matches.length - 1)]);
    }
  };

  return (
    <div className="finance-field finance-bank-field">
      <label htmlFor={`${id}-input`}>
        {label}{' '}
        {required && (
          <span className="finance-required" aria-hidden="true">
            *
          </span>
        )}
      </label>
      <div className="finance-bank-control">
        <input
          id={`${id}-input`}
          required
          value={query}
          placeholder="Tìm tên hoặc mã ngân hàng"
          autoComplete="off"
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={open}
          aria-controls={`${id}-list`}
          aria-activedescendant={open && matches.length > 0 ? `${id}-option-${Math.min(active, matches.length - 1)}` : undefined}
          onFocus={() => setOpen(true)}
          onBlur={() => setOpen(false)}
          onChange={event => {
            setQuery(event.target.value);
            onChange('');
            setActive(0);
            setOpen(true);
          }}
          onKeyDown={onKeyDown}
        />
        {open && (
          <div className="finance-bank-options" id={`${id}-list`} role="listbox" aria-label="Ngân hàng phù hợp">
            {matches.map((bank, index) => (
              <button
                key={bank.code}
                id={`${id}-option-${index}`}
                type="button"
                role="option"
                aria-selected={bank.code === bankCode}
                className={index === active ? 'active' : ''}
                onMouseDown={event => event.preventDefault()}
                onClick={() => select(bank)}
              >
                <strong>{bank.shortName}</strong>
                <small>{bank.name}</small>
              </button>
            ))}
            {matches.length === 0 && <p>Không tìm thấy ngân hàng phù hợp.</p>}
          </div>
        )}
      </div>
      {query && !bankCode && <small className="finance-bank-hint">Chọn một ngân hàng từ danh sách gợi ý.</small>}
    </div>
  );
};

export default BankSelector;
