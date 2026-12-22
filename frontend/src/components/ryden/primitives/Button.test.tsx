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
  it('testALinkButtonGoesToItsRouteWithItsState', () => {
    // 1.Arrange
    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<Button to="/there" state={{ from: 'home' }}>Go</Button>} />
          <Route path="/there" element={<Destination />} />
        </Routes>
      </MemoryRouter>,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('link', { name: 'Go' }));

    // 3.Assert
    expect(screen.getByText('arrived with home')).toBeInTheDocument();
  });

  it('testASubmitButtonSubmitsItsForm', () => {
    // 1.Arrange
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

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));

    // 3.Assert
    expect(screen.getByText('sent')).toBeInTheDocument();
  });

  it('testAButtonDoesNotSubmitByDefault', () => {
    // 1.Arrange / 2.Act
    render(<Button>Plain</Button>);

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Plain' })).toHaveAttribute('type', 'button');
  });

  it('testTheArrowBadgeDrawsTheGivenIcon', () => {
    // 1.Arrange / 2.Act
    render(
      <MemoryRouter>
        <Button withArrow to="/x" icon="bi-arrow-up" ariaLabel="Up">
          Less
        </Button>
      </MemoryRouter>,
    );

    // 3.Assert
    const link = screen.getByRole('link', { name: 'Up' });
    expect(link.querySelector('i')).toHaveClass('bi-arrow-up');
  });
});
