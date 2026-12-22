import { useState } from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import Button from './Button';

function Destination() {
  const location = useLocation();
  return <p>{`arrived with ${(location.state as { from?: string } | null)?.from ?? 'nothing'}`}</p>;
}

describe('Button', () => {
  it('links to the route carrying its state', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<Button to="/there" state={{ from: 'home' }}>Go</Button>} />
          <Route path="/there" element={<Destination />} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole('link', { name: 'Go' }));
    expect(screen.getByText('arrived with home')).toBeInTheDocument();
  });

  it('submits the form when it is a submit button', () => {
    function Form() {
      const [sent, setSent] = useState(false);
      return (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            setSent(true);
          }}
        >
          <Button type="submit">Send</Button>
          {sent ? <p>sent</p> : null}
        </form>
      );
    }
    render(<Form />);
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));
    expect(screen.getByText('sent')).toBeInTheDocument();
  });

  it('is a plain button that does not submit by default', () => {
    render(<Button>Plain</Button>);
    expect(screen.getByRole('button', { name: 'Plain' })).toHaveAttribute('type', 'button');
  });

  it('draws the given icon in the arrow badge', () => {
    render(
      <MemoryRouter>
        <Button withArrow to="/x" icon="bi-arrow-up" ariaLabel="Up">
          Less
        </Button>
      </MemoryRouter>,
    );
    const link = screen.getByRole('link', { name: 'Up' });
    expect(link.querySelector('i')).toHaveClass('bi-arrow-up');
  });
});
