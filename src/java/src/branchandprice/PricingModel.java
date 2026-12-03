package branchandprice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import general.Cluster;
import general.Instance;
import ilog.concert.IloConstraint;
import ilog.concert.IloException;
import ilog.concert.IloLinearNumExpr;
import ilog.concert.IloLinearNumExprIterator;
import ilog.concert.IloNumExpr;
import ilog.concert.IloNumVar;
import ilog.concert.IloObjective;
import ilog.cplex.IloCplex;

public class PricingModel
{
	// Input data
	private Master _master;
	private Instance _instance;
	private int p; // Points
	private int d; // Dimension
	private int _class;

	// Solver
    private IloCplex cplex;
    
    // Objective function
    private IloObjective obj;

    // Branching constraints
    private Map<BranchingDecision, IloConstraint> branchingConstraints; //Constraints added to enforce branching decisions

    // Variables
	private IloNumVar[] z;
	private IloNumVar[] r;
	private IloNumVar[] l;
	private IloNumVar[][] wl;
	private IloNumVar[][] wr;
	private IloNumVar[][] bl;
	private IloNumVar[][] br;
	
	// Parameters
	private static double _reducedCostThreshold = -0.0001; // Threshold for considering the objective as negative
	private static double _variableThreshold = 0.05; // Threshold for considering a variable as null
	private static boolean _stopWhenNegative = false;
	private static boolean _border = true; // If set to false then the pricing may generate duplicated columns by grabbing nearby points from a different class and negative reduced cost

	// Statistics
	private double _objValue;
	private double _solvingTime = 0;
	private int _generatedColumns = 0;
	
	// Creates a new solver instance for a particular pricing problem
    public PricingModel(Master master, int classID)
    {
    	_master = master;
        _instance = master.getInstance();
        _class = classID;

        p = _instance.getPoints();
		d = _instance.getDimension();
        
        this.buildModel();
    }

    // Build the MIP model
    private void buildModel()
    {
        try
        {
        	createSolver();
    		createVariables();
    	    createOrderingConstraints();
    	    createBindingLRWConstraints();
    	    createBindingWZConstraints();
    	    createNonemptyConstraints();
    	    createBorderConstraints();
    		createObjective();

            branchingConstraints = new HashMap<BranchingDecision, IloConstraint>();
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }
    
    private void createSolver() throws IloException
    {
        cplex = new IloCplex();
        cplex.setParam(IloCplex.Param.Advance, 0);
        cplex.setParam(IloCplex.Param.Threads, 1);
        cplex.setOut(null);

//        cplex.setParam(IloCplex.IntParam.AdvInd, 0);
//        cplex.setParam(IloCplex.IntParam.Threads, 1);
        
    	// The parameters cplex.uppercutoff = 0 and MIP integer solution limit = 1
    	// make Cplex stop as soon as it finds a solution with objective function < 0,
    	// but may degrade the performance since heuristics are not employed from nodes with
    	// relaxation objective >= 0, which are pruned
    	
        if( _stopWhenNegative == true )
        {
        	cplex.setParam(IloCplex.Param.MIP.Tolerances.UpperCutoff, _reducedCostThreshold);
        	cplex.setParam(IloCplex.Param.MIP.Limits.Solutions, 1);
        }
    }
    
	private void createVariables() throws IloException
	{
		z = new IloNumVar[p];
		r = new IloNumVar[d];
		l = new IloNumVar[d];
		wl = new IloNumVar[p][d];
		wr = new IloNumVar[p][d];
		
		for(int i=0; i<p; ++i)
	    	z[i] = cplex.boolVar("z" + i);

		for(int i=0; i<p; ++i)
		for(int t=0; t<d; ++t)
		{
		  	wl[i][t] = cplex.boolVar("wl" + i + "_" + t);
		  	wr[i][t] = cplex.boolVar("wr" + i + "_" + t);
		}

		for(int t=0; t<d; ++t)
	    	r[t] = cplex.numVar(_instance.min(t), _instance.max(t), "r" + t);

		for(int t=0; t<d; ++t)
	    	l[t] = cplex.numVar(_instance.min(t), _instance.max(t), "l" + t);
		
		if( _border == true )
		{
			bl = new IloNumVar[p][d];
			br = new IloNumVar[p][d];

			for(int i=0; i<p; ++i) if( _instance.getPoint(i).getClassID() == _class )
			for(int t=0; t<d; ++t)
			{
			  	bl[i][t] = cplex.boolVar("bl" + i + "_" + t);
			  	br[i][t] = cplex.boolVar("br" + i + "_" + t);
			}
		}
	}

	private void createOrderingConstraints() throws IloException
	{
		for(int t=0; t<d; ++t)
		{
			IloNumExpr lhs = cplex.linearIntExpr();

			lhs = cplex.sum(lhs, l[t]);
			lhs = cplex.sum(lhs, cplex.prod(-1, r[t]));
			
			cplex.addLe(lhs, 0);
		}
	}
	
	private void createBindingLRWConstraints() throws IloException
	{
		for(int i=0; i<p; ++i)
		for(int t=0; t<d; ++t)
		{
			double M = _instance.max(t) - _instance.min(t);
			
			IloNumExpr lhs1 = cplex.linearIntExpr();
			lhs1 = cplex.sum(lhs1, l[t]);
			lhs1 = cplex.sum(lhs1, cplex.prod(-M, wl[i][t]));
			cplex.addLe(lhs1, _instance.getPoint(i).get(t));

			IloNumExpr lhs2 = cplex.linearIntExpr();
			lhs2 = cplex.sum(lhs2, r[t]);
			lhs2 = cplex.sum(lhs2, cplex.prod(M, wr[i][t]));
			cplex.addGe(lhs2, _instance.getPoint(i).get(t));

			IloNumExpr lhs3 = cplex.linearIntExpr();
			lhs3 = cplex.sum(lhs3, l[t]);
			lhs3 = cplex.sum(lhs3, cplex.prod(-M, wl[i][t]));
			cplex.addGe(lhs3, _instance.getPoint(i).get(t) - M);

			IloNumExpr lhs4 = cplex.linearIntExpr();
			lhs4 = cplex.sum(lhs4, r[t]);
			lhs4 = cplex.sum(lhs4, cplex.prod(M, wr[i][t]));
			cplex.addLe(lhs4, _instance.getPoint(i).get(t) + M);
		}
	}
	
	private void createBindingWZConstraints() throws IloException
	{
	    for(int i=0; i<p; ++i) if( _instance.getPoint(i).getClassID() != _class )
		{
			IloNumExpr lhs = cplex.linearIntExpr();
			lhs = cplex.sum(lhs, z[i]);
			
			for(int t=0; t<d; ++t)
			{
				lhs = cplex.sum(lhs, wl[i][t]);
				lhs = cplex.sum(lhs, wr[i][t]);
			}
			
			cplex.addGe(lhs, 1);
		}

	    for(int i=0; i<p; ++i)
		for(int t=0; t<d; ++t)
		{
			IloNumExpr lhs = cplex.linearIntExpr();
			lhs = cplex.sum(lhs, z[i]);
			lhs = cplex.sum(lhs, wl[i][t]);
			lhs = cplex.sum(lhs, wr[i][t]);
			cplex.addLe(lhs, 1);
		}
	}

	private void createNonemptyConstraints() throws IloException
	{
		IloNumExpr lhs = cplex.linearIntExpr();

		for(int i=0; i<p; ++i) if( _class == _instance.getPoint(i).getClassID() )
			lhs = cplex.sum(lhs, z[i]);
			
		cplex.addGe(lhs, 1);
	}

	private void createBorderConstraints() throws IloException
	{
		if( _border == false )
			return;

		for(int t=0; t<d; ++t)
		{
			IloNumExpr lhs1 = cplex.linearIntExpr();
			IloNumExpr lhs2 = cplex.linearIntExpr();
			IloNumExpr lhs3 = cplex.linearIntExpr();
			IloNumExpr lhs4 = cplex.linearIntExpr();
			
			lhs3 = cplex.sum(lhs3, cplex.prod(-1, l[t]));
			lhs4 = cplex.sum(lhs4, cplex.prod(-1, r[t]));
			
			for(int i=0; i<p; ++i) if( _instance.getPoint(i).getClassID() == _class )
			{
				lhs1 = cplex.sum(lhs1, bl[i][t]);
				lhs2 = cplex.sum(lhs2, br[i][t]);
				lhs3 = cplex.sum(lhs3, cplex.prod(_instance.getPoint(i).get(t), bl[i][t]));
				lhs4 = cplex.sum(lhs4, cplex.prod(_instance.getPoint(i).get(t), br[i][t]));
			}

			cplex.addEq(lhs1, 1);
			cplex.addEq(lhs2, 1);
			cplex.addEq(lhs3, 0);
			cplex.addEq(lhs4, 0);
		}

		for(int t=0; t<d; ++t)
		for(int i=0; i<p; ++i) if( _instance.getPoint(i).getClassID() == _class )
		{
			IloNumExpr lhs1 = cplex.linearIntExpr();
			IloNumExpr lhs2 = cplex.linearIntExpr();

			lhs1 = cplex.sum(lhs1, bl[i][t]);
			lhs1 = cplex.sum(lhs1, cplex.prod(-1, z[i]));
			lhs2 = cplex.sum(lhs2, br[i][t]);
			lhs2 = cplex.sum(lhs2, cplex.prod(-1, z[i]));
			
			cplex.addLe(lhs1, 0);
			cplex.addLe(lhs2, 0);
		}
	}

	private void createObjective() throws IloException
	{
		IloNumExpr fobj = cplex.linearNumExpr();

		for(int i=0; i<p; ++i) if( _class != _instance.getPoint(i).getClassID() )
			fobj = cplex.sum(fobj, z[i]);
		
		obj = cplex.addMinimize(fobj);
	}
	
	// Main method for solving the pricing problem
    public List<Cluster> generateColumns(double timeLimit)
    {
        List<Cluster> newPatterns = new ArrayList<>();
        
        if( timeLimit < 0.5 )
        	return newPatterns;
        
        try
        {
            cplex.setParam(IloCplex.Param.TimeLimit, timeLimit); //set time limit in seconds
//            cplex.exportModel("/home/javier/Escritorio/pricing" + _class + ".lp");

       		// Solve the problem and check the solution status
            double start = System.currentTimeMillis();
            boolean solved = cplex.solve();
            
            _solvingTime += (System.currentTimeMillis() - start) / 1000.0;
            _objValue = cplex.getObjValue();

       		if( cplex.getCplexStatus() == IloCplex.CplexStatus.AbortTimeLim ) // Aborted due to time limit
       			return newPatterns;

            if( _stopWhenNegative == false )
            {
           		if( cplex.getStatus() == IloCplex.Status.Infeasible ) // Pricing problem infeasible
           			throw new RuntimeException("Pricing problem infeasible");
           		
            	if( solved == false || cplex.getStatus() != IloCplex.Status.Optimal )
           			throw new RuntimeException("Pricing problem solve failed! Status: " + cplex.getStatus() + ", obj: " + cplex.getObjValue());
            }
            else
            {
           		if( cplex.getStatus() != IloCplex.Status.Infeasible && cplex.getObjValue() > -_reducedCostThreshold )
           			throw new RuntimeException("Pricing problem solve failed! Status: " + cplex.getStatus() + ", obj: " + cplex.getObjValue());
            }
            
//            System.out.println("Pricing problem solved - Obj = " + cplex.getObjValue() + ", sols = " + cplex.getSolnPoolNsolns());
//            
//            for(IloNumVar var: z) if( cplex.getValue(var) != 0 )
//            	System.out.println("  " + var.getName() + " = " + cplex.getValue(var));
//            
//            for(int i=0; i<_instance.getPoints(); ++i)
//            for(int t=0; t<_instance.getDimension(); ++t)
//            {
//            	if( cplex.getValue(f[i][t]) != 0 )
//            		System.out.println("  " + f[i][t].getName() + " = " + cplex.getValue(f[i][t]));
//
//            	if( cplex.getValue(l[i][t]) != 0 )
//            		System.out.println("  " + l[i][t].getName() + " = " + cplex.getValue(l[i][t]));
//            }

            // Generate new column if it has negative reduced cost
            if( cplex.getStatus() != IloCplex.Status.Infeasible )
            { 
            	int nsols = cplex.getSolnPoolNsolns();
            	int found = 0;
            	for (int j = 0; j < nsols; j++)
            	{
//            		System.out.println(" => Solution " + j + ", Pricing obj: " + cplex.getObjValue(j) + " - Dual of class constr: " + _master.getDuals()[p + _class]);
					if (cplex.getObjValue(j) <= _reducedCostThreshold)
					{ 
		                Cluster cluster = new Cluster(_class);
		                double[] values = cplex.getValues(z, j);
		
		                for(int i=0; i<_instance.getPoints(); ++i)
		                {
//		                	if( values[i] != 0 )
//		                		System.out.println("z[" + i + "] = " + values[i] + ", obj: " + getObjCoef(z[i]) + " - Point: " + _instance.getPoint(i));
		                	
		                  	if( values[i] > 1 - _variableThreshold && _instance.getPoint(i).getClassID() == _class )
		                   		cluster.add(_instance.getPoint(i));
		                }
		                
		                if( newPatterns.contains(cluster) == false )
		                	newPatterns.add(cluster);

//		                System.out.print(" -> " + cluster + ", Mis: " + cluster.objective(_instance) + ", {");
//		                for(Point p: cluster.misclassified(_instance))
//		                	System.out.print(p.getId() + " ");
//		                System.out.println("}");
//		                
//		                System.out.println("Point 124: " + _instance.getPoint(124));
		                
		                found++;
		                if( found >= Pricing.getMaxColsPerClassPricing() )
		                	break;
					}
				}
            }
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
        
        _generatedColumns += newPatterns.size();
        return newPatterns;
    }
    
    double getObjCoef(IloNumVar var) throws IloException {
        IloLinearNumExpr expr = (IloLinearNumExpr) obj.getExpr();
        IloLinearNumExprIterator it = expr.linearIterator();
        while (it.hasNext()) {
            if (it.nextNumVar().equals(var)) {
                return it.getValue();
            }
        }
        return 0.0;
    }

    // Update the objective function of the pricing problem with the new dual information. The dual values are stored in the pricing problem.
    public void updateObjective()
    {
        try
        {
            double[] dualCosts = _master.getDuals();
    		IloNumExpr fobj = cplex.linearNumExpr();
    		
//    		for(int i=0; i<p+2; ++i) if( dualCosts[i] != 0 )
//    			System.out.println("dual[" + i + "] = " + dualCosts[i]);

//    		System.out.println("Class " + _class);

    		for(int i=0; i<p; ++i) if( _class != _instance.getPoint(i).getClassID() )
    		{
    			fobj = cplex.sum(fobj, cplex.prod(1 - dualCosts[p+i], z[i]));
//    			System.out.println("Obj coeff z[" + i + "] = " + 1);
    		}
    		
    		for(int i=0; i<p; ++i) if( _class == _instance.getPoint(i).getClassID() )
    		{
    			fobj = cplex.sum(fobj, cplex.prod(-dualCosts[i], z[i]));
//    			System.out.println("Obj coeff z[" + i + "] = " + -dualCosts[i]);
    		}
    		
    		fobj = cplex.sum(fobj, dualCosts[2*p + _class]);
            obj.setExpr(fobj);
           
//            System.out.println("Class #" + _class + " - Pricing obj set: " + obj);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }

    // Close the pricing problem
    public void close()
    {
        cplex.end();
    }

    // Listen to branching decisions. The pricing problem is changed by the branching decisions.
    public void performBranching(BranchingDecision sc)
    {
    	if( sc instanceof BranchOnSide )
    		performBranchingOnSide((BranchOnSide)sc);
    	
    	if (sc instanceof BranchOnOutlier )
    		performBranchingOnOutlier((BranchOnOutlier)sc);

    	if (sc instanceof BranchRyanFoster )
    		performBranchingRyanFoster((BranchRyanFoster)sc);
    }
    
    private void performBranchingOnSide(BranchOnSide sc)
    {
    	if( _border == false )
    		throw new RuntimeException("Pricing model does not support side branching without border constraints!");

    	if( _instance.getPoint(sc.getPoint()).getClassID() != _class )
    		return;
    	
        try
        {
//        	System.out.println("Pricing: Perform branching " + sc);
        	
           	IloNumExpr lhs = cplex.linearIntExpr();
            IloConstraint branchingConstraint = null;

         	if( sc.appliesToMaxSide() )
           		lhs = cplex.sum(lhs, r[sc.getDimension()]);
           	else
           		lhs = cplex.sum(lhs, l[sc.getDimension()]);
            	
           	if( sc.isLowerBound() )
           	{
           		lhs = cplex.sum(lhs, cplex.prod(-sc.getThreshold() + _instance.min(sc.getDimension()), z[sc.getPoint()]));
           		branchingConstraint = cplex.addGe(lhs, _instance.min(sc.getDimension()));
           	}
           	else
           	{
           		lhs = cplex.sum(lhs, cplex.prod(-sc.getThreshold() + _instance.max(sc.getDimension()), z[sc.getPoint()]));
           		branchingConstraint = cplex.addLe(lhs, _instance.max(sc.getDimension()));
           	}
                
            branchingConstraints.put(sc, branchingConstraint);

//            System.out.println(">>> Branching constraint added: ");
//            System.out.println("    " + sc);
//            System.out.println("    " + branchingConstraint);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }
    
    private void performBranchingOnOutlier(BranchOnOutlier sc)
    {
        try
        {
//        	System.out.println("Pricing: Perform branching " + sc);
        	
           	IloNumExpr lhs = cplex.linearIntExpr();
           	lhs = cplex.sum(lhs, z[sc.getPoint()]);

           	IloConstraint branchingConstraint = sc.mustBeOutlier() ? cplex.addEq(lhs, 0) : cplex.addLe(lhs, 1);
            branchingConstraints.put(sc, branchingConstraint);

//            System.out.println(">>> Branching constraint added: ");
//            System.out.println("    " + sc);
//            System.out.println("    " + branchingConstraint);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }

    private void performBranchingRyanFoster(BranchRyanFoster sc)
    {
        try
        {
//        	System.out.println("Pricing: Perform branching " + sc);
        	
    		IloNumExpr lhs = cplex.linearIntExpr();
    		IloConstraint branchingConstraint = null;
    		
        	if( sc.areTogether() == true )
        	{
        		lhs = cplex.sum(lhs, z[sc.getFirstIndex()]);
        		lhs = cplex.sum(lhs, cplex.prod(-1, z[sc.getSecondIndex()]));

           		branchingConstraint = cplex.addEq(lhs, 0);
        	}
        	else
        	{
        		lhs = cplex.sum(lhs, z[sc.getFirstIndex()]);
        		lhs = cplex.sum(lhs, z[sc.getSecondIndex()]);

           		branchingConstraint = cplex.addLe(lhs, 1);
        	}
        	
            branchingConstraints.put(sc, branchingConstraint);

//            System.out.println(">>> Branching constraint added: ");
//            System.out.println("    " + sc);
//            System.out.println("    " + branchingConstraint);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }
    
    // When the Branch-and-Price algorithm backtracks, branching decisions are reversed.
    public void reverseBranching(BranchingDecision sc)
    {
        try
        {
//        	System.out.println("Pricing: Reverse branching " + sc);
            cplex.remove(branchingConstraints.get(sc));

//            System.out.println(">>> Branching decision reversed: ");
//            System.out.println("    " + sc);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }
    
    public static void stopWhenNegative(boolean value)
    {
    	_stopWhenNegative = value;
    }
    
    public static boolean stopWhenNegative()
    {
    	return _stopWhenNegative;
    }
    
    public double getSolvingTime()
    {
    	return _solvingTime;
    }
    
    public int getGeneratedColumns()
    {
    	return _generatedColumns;
    }
    
    public double getObjValue()
    {
    	return _objValue;
    }
}
